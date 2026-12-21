package com.dageban.chat;

import com.dageban.auth.UserMapper;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import com.dageban.gathering.SensitiveWords;
import com.dageban.verify.Notifications;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Service
class ChatService {
    record Sent(long gatheringId, ChatMapper.Message data) {}
    record Recall(long messageId, long recalledBy, boolean recalledByInitiator, LocalDateTime recalledAt) {}
    record Recalled(long gatheringId, Recall data) {}
    record Blocked(long gatheringId, long userId) {}
    private static final Pattern IMAGE = Pattern.compile("/uploads/[0-9]{4}/(?:0[1-9]|1[0-2])/[A-Za-z0-9-]+\\.(?:png|jpg)");
    private final ChatMapper mapper;
    private final RoomAccess rooms;
    private final SensitiveWords words;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final ChatLimits limits;
    private final Notifications notifications;
    @org.springframework.beans.factory.annotation.Value("${UPLOAD_DIR:var/uploads}")
    private java.nio.file.Path uploads;

    ChatService(ChatMapper mapper, RoomAccess rooms, SensitiveWords words,
                ObjectMapper json, ApplicationEventPublisher events, Clock clock,
                ChatLimits limits, Notifications notifications) {
        this.mapper=mapper; this.rooms=rooms; this.words=words;
        this.json=json; this.events=events; this.clock=clock;
        this.limits=limits; this.notifications=notifications;
    }

    @Transactional(readOnly = true)
    List<ChatMapper.History> history(long id, UserMapper.Account account, Long cursor, int requested) {
        if (account.role() != 0) throw new BusinessException(ErrorCode.FORBIDDEN);
        var access=rooms.current(id,account.id());
        access.requireReadable();
        return mapper.history(access.roomId(), cursor == null ? Long.MAX_VALUE : cursor, requested)
                .stream().map(this::decode).toList();
    }

    private ChatMapper.History decode(ChatMapper.History row) {
        if (row.extra() == null) return row;
        try {
            return new ChatMapper.History(row.id(), row.roomId(), row.senderId(), row.senderNickname(),
                    row.senderAvatar(), row.roleTag(), row.msgType(), row.content(),
                    json.readTree(row.extra().toString()), null, row.createdAt(), row.recalled(), row.recalledByInitiator());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private ChatMapper.Access lockRoom(long id, UserMapper.Account account) {
        if (account.role() != 0 || mapper.lockGathering(id) == null) throw new BusinessException(ErrorCode.FORBIDDEN);
        var access = rooms.current(id, account.id());
        access.requireReadable();
        return access;
    }

    @Transactional
    void recall(long id, long messageId, UserMapper.Account account) {
        var access = lockRoom(id, account);
        if ("READONLY".equals(access.restriction())) throw new BusinessException(ErrorCode.INVALID_STATE);
        boolean host = access.roleTag() == 1;
        var original = mapper.original(access.roomId(), messageId);
        if (original == null || (!host && original.senderId() != account.id())) throw new BusinessException(ErrorCode.FORBIDDEN);
        if (original.recalled()) throw new BusinessException(ErrorCode.INVALID_STATE);
        var now = LocalDateTime.now(clock).withNano(0);
        if (!host && now.isAfter(original.createdAt().plusMinutes(2))) throw new BusinessException(ErrorCode.TIME_WINDOW);
        if (mapper.recall(access.roomId(), messageId, account.id(), now) != 1) throw new BusinessException(ErrorCode.INVALID_STATE);
        events.publishEvent(new Recalled(id, new Recall(messageId, account.id(), host, now)));
    }

    @Transactional
    void block(long id, long userId, UserMapper.Account account) {
        var host = lockRoom(id, account);
        if (host.roleTag() != 1) throw new BusinessException(ErrorCode.FORBIDDEN);
        if (account.id() == userId) throw new BusinessException(ErrorCode.VALIDATION);
        if (mapper.blocked(id, userId) != null) throw new BusinessException(ErrorCode.DUPLICATE);
        var target = rooms.current(id, userId);
        var now = LocalDateTime.now(clock).withNano(0);
        if (target.roleTag() == 2) {
            if (mapper.releaseSeat(id, now) != 1 || mapper.removeMember(id, userId, now) != 1) {
                throw new BusinessException(ErrorCode.INVALID_STATE);
            }
            mapper.reopen(id);
        }
        mapper.block(id, userId, account.id(), now);
        events.publishEvent(new Blocked(id, userId));
        if (target.roleTag() == 2) {
            notifications.send(userId, "GATHERING_REMOVED", "已被移出组局", "发起人已将你移出本局，不影响信誉分。", id);
        }
    }

    @Transactional
    void send(long id, UserMapper.Account account, String type, String content, JsonNode extra, String clientMsgId) {
        long userId = account.id();
        var access = lockRoom(id, account);
        if ("READONLY".equals(access.restriction())) throw new BusinessException(ErrorCode.FORBIDDEN,"聊天室已转为只读");
        boolean guest = access.roleTag() == 3;
        if (guest) {
            if (!"TEXT".equals(type)) throw new BusinessException(ErrorCode.FORBIDDEN);
            if (content != null && content.codePointCount(0, content.length()) > 200) throw new BusinessException(ErrorCode.VALIDATION);
            if (!mapper.canConsult(userId, LocalDateTime.now(clock))) {
                throw new BusinessException(ErrorCode.CREDIT_RESTRICTED, "信誉受限或冻结期间无法以访客身份发言");
            }
        }
        int kind; String extraJson=null;
        if("TEXT".equals(type)) {
            kind=1;
            if(content==null||content.isBlank()||content.length()>1000) throw new BusinessException(ErrorCode.VALIDATION);
            if(words.contains(content)) throw new BusinessException(ErrorCode.SENSITIVE_WORD);
        } else if("IMAGE".equals(type)) {
            kind=2;
            if (content == null || !IMAGE.matcher(content).matches() || !java.nio.file.Files.isRegularFile(uploads.resolve(content.substring(9)))) throw new BusinessException(ErrorCode.VALIDATION);
        } else if("LOCATION".equals(type)) {
            kind=3;
            if(content==null||content.isBlank()||content.length()>1000||extra==null||extra.size()!=5
                    ||!extra.hasNonNull("poiId")||!extra.get("poiId").isTextual()||!extra.hasNonNull("name")||!extra.get("name").isTextual()
                    ||!extra.hasNonNull("address")||!extra.get("address").isTextual()||!extra.hasNonNull("lat")||!extra.get("lat").isNumber()
                    ||!extra.hasNonNull("lng")||!extra.get("lng").isNumber()||!Double.isFinite(extra.get("lat").asDouble())
                    ||!Double.isFinite(extra.get("lng").asDouble())||Math.abs(extra.get("lat").asDouble())>90||Math.abs(extra.get("lng").asDouble())>180)
                throw new BusinessException(ErrorCode.VALIDATION);
            if(words.contains(content,extra.get("name").asText(),extra.get("address").asText())) throw new BusinessException(ErrorCode.SENSITIVE_WORD);
            try { extraJson=json.writeValueAsString(extra); } catch(Exception ex) { throw new IllegalStateException(ex); }
        } else throw new BusinessException(ErrorCode.VALIDATION);
        if (guest) {
            if (mapper.guestCount(access.roomId(), userId) >= 5) throw new BusinessException(ErrorCode.RATE_LIMITED);
            limits.reserveGuest(userId);
        }
        var now = LocalDateTime.now(clock).withNano(0);
        mapper.insert(access.roomId(), userId, access.roleTag(), kind, content, extraJson, now);
        var result = new ChatMapper.Message(mapper.insertedId(), access.roomId(), userId, access.nickname(),
                access.avatar(), access.roleTag(), kind, content, extraJson == null ? null : extra, clientMsgId, now);
        events.publishEvent(new Sent(id, result));
    }
}
