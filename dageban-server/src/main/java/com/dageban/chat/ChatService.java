package com.dageban.chat;

import com.dageban.auth.UserMapper;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import com.dageban.gathering.SensitiveWords;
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
    private static final Pattern IMAGE = Pattern.compile("/uploads/[0-9]{4}/(?:0[1-9]|1[0-2])/[A-Za-z0-9-]+\\.(?:png|jpg)");
    private final ChatMapper mapper;
    private final RoomAccess rooms;
    private final SensitiveWords words;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Value("${UPLOAD_DIR:var/uploads}")
    private java.nio.file.Path uploads;

    ChatService(ChatMapper mapper, RoomAccess rooms, SensitiveWords words,
                ObjectMapper json, ApplicationEventPublisher events, Clock clock) {
        this.mapper=mapper; this.rooms=rooms; this.words=words;
        this.json=json; this.events=events; this.clock=clock;
    }

    @Transactional(readOnly = true)
    List<ChatMapper.Message> history(long id, UserMapper.Account account, Long cursor, int requested) {
        if (account.role() != 0) throw new BusinessException(ErrorCode.FORBIDDEN);
        var access=rooms.current(id,account.id());
        if(access.locked()) throw new BusinessException(ErrorCode.FORBIDDEN);
        return mapper.history(access.roomId(), cursor == null ? Long.MAX_VALUE : cursor, requested)
                .stream().map(this::decode).toList();
    }

    private ChatMapper.Message decode(ChatMapper.Message row) {
        if (row.extra() == null) return row;
        try {
            return new ChatMapper.Message(row.id(), row.roomId(), row.senderId(), row.senderNickname(),
                    row.senderAvatar(), row.roleTag(), row.msgType(), row.content(),
                    json.readTree(row.extra().toString()), null, row.createdAt());
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Transactional
    void send(long id, UserMapper.Account account, String type, String content, JsonNode extra, String clientMsgId) {
        long userId = account.id();
        if(account.role()!=0) throw new BusinessException(ErrorCode.FORBIDDEN);
        var gathering = mapper.lockGathering(id);
        if(gathering==null) throw new BusinessException(ErrorCode.FORBIDDEN);
        var access=rooms.current(id,userId);
        access.requireReadable();
        if ("READONLY".equals(access.restriction())) throw new BusinessException(ErrorCode.FORBIDDEN,"聊天室已转为只读");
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
        var now = LocalDateTime.now(clock).withNano(0);
        mapper.insert(access.roomId(), userId, access.roleTag(), kind, content, extraJson, now);
        var result = new ChatMapper.Message(mapper.insertedId(), access.roomId(), userId, access.nickname(),
                access.avatar(), access.roleTag(), kind, content, extraJson == null ? null : extra, clientMsgId, now);
        events.publishEvent(new Sent(id, result));
    }
}
