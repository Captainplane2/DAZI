package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.credit.CreditService;
import com.dageban.credit.CreditService.Reason;
import com.dageban.chat.ChatLimits;
import com.dageban.credit.Reputation;
import com.dageban.social.FeedbackService;
import com.dageban.gathering.GatheringController.AttendanceItem;
import com.dageban.gathering.RecommendationService;
import com.dageban.gathering.Tags;
import com.dageban.common.BusinessException;
import com.dageban.common.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static com.dageban.common.ErrorCode.*;

@Service
public class GatheringService {
    private final GatheringMapper mapper;

    private final Clock clock;
    private final SensitiveWords sensitiveWords;
    private final Tags tags;

    private final com.dageban.verify.Notifications notices;
    private final ApplicationEventPublisher events;

    private final CreditService credit;
    private final TransactionTemplate transactions;
    private final ChatLimits chatLimits;
    private final Reputation reputation;
    private final FeedbackService feedback;
    private final RecommendationService recommendations;

    GatheringService(GatheringMapper mapper, Clock clock, SensitiveWords sensitiveWords, CreditService credit,
                     com.dageban.verify.Notifications notices, ApplicationEventPublisher events,
                     TransactionTemplate transactions, ChatLimits chatLimits, Reputation reputation,
                     FeedbackService feedback, RecommendationService recommendations, Tags tags) {
        this.transactions = transactions;
        this.chatLimits = chatLimits;
        this.reputation = reputation;
        this.feedback = feedback;
        this.recommendations = recommendations;
        this.tags = tags;
        this.credit = credit;
        this.notices = notices;
        this.events = events;
        this.mapper = mapper;
        this.clock = clock;
        this.sensitiveWords = sensitiveWords;
    }

    record Point(BigDecimal lat, BigDecimal lng) {
        static Point resolve(String school, BigDecimal lat, BigDecimal lng) {
            if ((lat == null) != (lng == null)) throw new BusinessException(VALIDATION, "lat 与 lng 必须一起提供");
            if (lat != null) return new Point(lat, lng);
            return switch (school) {
                case "HNU" -> new Point(new BigDecimal("28.1802"), new BigDecimal("112.9445"));
                case "HUNNU" -> new Point(new BigDecimal("28.1897"), new BigDecimal("112.9442"));
                case "CSU" -> new Point(new BigDecimal("28.1558"), new BigDecimal("112.9367"));
                default -> throw new BusinessException(FORBIDDEN);
            };
        }
    }

    @Transactional
    public GatheringView publish(Account account, PublishRequest request) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        if (request.minPeople() > request.maxPeople()) throw new BusinessException(VALIDATION, "最少人数不能超过最多人数");
        Point point = Point.resolve(account.schoolCode(), request.lat(), request.lng());
        // 对同一发起人串行检查额度，防止并发发布同时通过上限校验。
        var publisher = mapper.lockPublisher(account.id());
        LocalDateTime now = LocalDateTime.now(clock);
        if (publisher.frozenUntil() != null && !publisher.frozenUntil().isAfter(now)) {
            credit.recover(account.id(), now);
            publisher = mapper.lockPublisher(account.id());
        }
        sensitiveWords.requireClean(request.title(), request.description());
        if (!request.startTime().isAfter(now) || !request.endTime().isAfter(request.startTime())) {
            throw new BusinessException(VALIDATION, "开场须晚于当前时间，结束须晚于开场");
        }
        if (publisher.creditScore() < 60 || publisher.frozenUntil() != null && publisher.frozenUntil().isAfter(now)) {
            throw new BusinessException(CREDIT_RESTRICTED);
        }
        if (request.genderLimit() != 0) {
            if (publisher.verifyLevel() < 2) throw new BusinessException(LEVEL_REQUIRED);
            if (publisher.gender() != request.genderLimit()) throw new BusinessException(FORBIDDEN);
        }
        if (mapper.activeCount(account.id()) >= (publisher.verifyLevel() == 2 ? 3 : 1)) {
            throw new BusinessException(LIMIT_EXCEEDED);
        }
        mapper.insert(account.id(), account.schoolCode(), request, point,
                tags.presets(request.presetTags()), tags.custom(request.customTags()));
        long id = mapper.insertedId();
        mapper.addHost(id, account.id());
        mapper.openRoom(id);
        return detail(account, id);
    }

    @Transactional
    public GatheringView join(Account account, long id, boolean force) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        // 与点名保持组局 → 用户锁序，仍在统计参与数前串行锁定用户。
        GatheringView gathering = mapper.lockGathering(id);
        var user = mapper.lockPublisher(account.id());
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.schoolScope == 1 && !gathering.initiatorSchool.equals(account.schoolCode())) throw new BusinessException(FORBIDDEN);
        chatLimits.requireJoin(id, account.id());
        LocalDateTime now = LocalDateTime.now(clock);
        if (user.frozenUntil() != null && !user.frozenUntil().isAfter(now)) {
            credit.recover(account.id(), now);
            user = mapper.lockPublisher(account.id());
        }
        if (user.frozenUntil() != null && user.frozenUntil().isAfter(now)) throw new BusinessException(CREDIT_RESTRICTED);
        if (gathering.genderLimit != 0) {
            if (user.verifyLevel() < 2) throw new BusinessException(LEVEL_REQUIRED);
            if (user.gender() != gathering.genderLimit) throw new BusinessException(FORBIDDEN);
        }
        if (gathering.status != 1 || !gathering.startTime.isAfter(now)) throw new BusinessException(INVALID_STATE);
        Integer memberStatus = mapper.memberStatus(id, account.id());
        if (memberStatus != null && memberStatus == 1) throw new BusinessException(DUPLICATE);
        int joined = mapper.activeParticipations(account.id());
        if (user.creditScore() < 60 && joined >= 1) throw new BusinessException(CREDIT_RESTRICTED);
        if (joined >= (user.verifyLevel() == 2 ? 5 : 2)) throw new BusinessException(LIMIT_EXCEEDED);
        if (!force) {
            var conflicts = mapper.conflicts(account.id(), id, gathering.startTime, gathering.endTime);
            if (!conflicts.isEmpty()) throw new BusinessException(TIME_CONFLICT, TIME_CONFLICT.message(), Map.of("conflicts", conflicts));
        }
        if (mapper.increase(id, LocalDateTime.now(clock)) == 0) throw new BusinessException(INVALID_STATE);
        mapper.upsertMember(id, account.id());
        boolean full = gathering.currentPeople + 1 == gathering.maxPeople;
        if (full) {
            mapper.setRoom(id, 2, null);
            notifyMembers(id, gathering.title, true);
        }
        return detail(account, id);
    }

    @Transactional
    public GatheringView quit(Account account, long id) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId == account.id()) throw new BusinessException(LIMIT_EXCEEDED);
        LocalDateTime now = LocalDateTime.now(clock);
        if (mapper.quitMember(id, account.id(), now) == 0 || mapper.decrease(id, now) == 0) {
            throw new BusinessException(INVALID_STATE);
        }
        if (now.isAfter(gathering.startTime.minusMinutes(gathering.freeCancelMinutes))) {
            credit.change(account.id(), id, Reason.LATE_QUIT, -5, now);
        }
        if (gathering.status == 2) mapper.setRoom(id, 1, null);
        var members = mapper.activeMembers(id);
        events.publishEvent(new RoomChanged(id, "有成员退出", Set.copyOf(members)));
        chatLimits.recordQuit(account.id());
        return detail(account, id);
    }

    @Transactional
    public GatheringView cancel(Account account, long id) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId != account.id()) throw new BusinessException(FORBIDDEN);
        LocalDateTime now = LocalDateTime.now(clock);
        if (mapper.cancel(id, account.id(), now) == 0) throw new BusinessException(INVALID_STATE);
        int guests = gathering.currentPeople - 1;
        if (guests > 0 && now.isAfter(gathering.startTime.minusMinutes(gathering.freeCancelMinutes))) {
            credit.change(account.id(), id, Reason.INITIATOR_CANCEL, -Math.min(20, 5 + 3 * guests), now);
        }
        mapper.setRoom(id, 3, now);
        notifyMembers(id, gathering.title, false);
        return detail(account, id);
    }

    @Transactional
    public GatheringView attendance(Account account, long id, List<AttendanceItem> items) {
        var gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId != account.id()) throw new BusinessException(FORBIDDEN);
        var marks = new TreeMap<Long, Integer>();
        for (var item : items) {
            if (marks.put(item.userId(), item.attendanceStatus()) != null) throw new BusinessException(VALIDATION);
        }
        var now = LocalDateTime.now(clock);
        if (marks.values().stream().anyMatch(status -> status != 1 && status != 2)) {
            throw new BusinessException(VALIDATION);
        }
        var start = gathering.startTime;
        var deadline = start.plusMinutes(gathering.attendanceWindowMinutes);
        var windowEnd = deadline.isBefore(gathering.endTime) ? deadline : gathering.endTime;
        if (now.isBefore(start.minusMinutes(gathering.attendanceWindowMinutes)) || !now.isBefore(windowEnd)) {
            throw new BusinessException(TIME_WINDOW);
        }
        if (now.isBefore(start) && marks.containsValue(2)) throw new BusinessException(TIME_WINDOW);
        if (now.isBefore(start) && gathering.currentPeople < gathering.minPeople) throw new BusinessException(INVALID_STATE);
        if (!now.isBefore(start) && gathering.status != 3) throw new BusinessException(INVALID_STATE);
        if (now.isAfter(start) && !now.isBefore(gathering.endTime)) throw new BusinessException(INVALID_STATE);
        if (!mapper.activeMembers(id).containsAll(marks.keySet())) throw new BusinessException(FORBIDDEN);
        for (var mark : marks.entrySet()) {
            if (mapper.markAttendance(id, mark.getKey(), mark.getValue(), now) != 1) throw new BusinessException(INVALID_STATE);
        }
        return detail(account, id);
    }

    private void notifyMembers(long id, String title, boolean full) {
        if (!full) mapper.clearAttendance(id);
        String text = full ? "组局已满员" : "组局已取消";
        var members = mapper.activeMembers(id);
        for (long userId : members) {
            notices.send(userId, full ? "GATHERING_FULL" : "GATHERING_CANCELLED", text, title + "：" + text, id);
        }
        events.publishEvent(new RoomChanged(id, text, Set.copyOf(members)));
    }

    public record RoomChanged(long gatheringId, String content, Set<Long> members) {}

    private void roomChanged(long id, String content) {
        events.publishEvent(new RoomChanged(id, content, Set.copyOf(mapper.activeMembers(id))));
    }

    @Scheduled(fixedDelayString = "${gathering.scan-delay-ms:60000}")
    public void scanStatuses() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (long userId : credit.expired(now)) {
            transactions.executeWithoutResult(tx -> credit.recover(userId, now));
        }
        // 候选查询不加锁，每局单独提交，避免持有上一局的用户锁再锁下一局。
        for (long id : mapper.dueIds(now)) {
            transactions.executeWithoutResult(tx -> scanGathering(id, now));
        }
    }

    private void scanGathering(long id, LocalDateTime now) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) return;
        int status = gathering.status;
        if ((status == 1 || status == 2) && !gathering.startTime.isAfter(now)) {
            if (gathering.currentPeople < gathering.minPeople) {
                mapper.setStatus(id, 5);
                mapper.setRoom(id, 3, now);
                notifyMembers(id, gathering.title, false);
                return;
            }
            status = 3;
            mapper.setStatus(id, status);
            mapper.setRoom(id, 2, null);
            roomChanged(id, "活动已开始");
        }
        // 补扫可能跨过开局、结束和只读三个时点，按原结束时间计算期限。
        if (status == 3 && !gathering.endTime.isAfter(now)) {
            status = 4;
            mapper.setStatus(id, status);
            LocalDateTime readonlyAt = gathering.endTime.plusHours(24);
            mapper.setRoom(id, readonlyAt.isAfter(now) ? 2 : 3, readonlyAt);
            if (!readonlyAt.isAfter(now)) roomChanged(id, "聊天室已转为只读");
        } else if (status == 4) {
            if (mapper.makeRoomReadOnly(id, now) > 0) roomChanged(id, "聊天室已转为只读");
        }
        // 短局可能先结束再到点名截止时间，补扫时也要归档。
        var attendanceDeadline = gathering.startTime.plusMinutes(gathering.attendanceWindowMinutes);
        if (attendanceDeadline.isAfter(gathering.endTime)) attendanceDeadline = gathering.endTime;
        if ((status == 3 || status == 4) && !now.isBefore(attendanceDeadline)) {
            mapper.archiveAttendance(id, attendanceDeadline);
        }
        if (status == 4 && !now.isBefore(gathering.endTime.plusHours(24)) && mapper.claimSettlement(id, now) == 1) {
            var members = mapper.settlement(id);
            for (var member : members) {
                int votes = member.absentVotes();
                boolean majority = members.size() >= 3 && votes >= 2 && 2 * votes > members.size() - 1;
                if (member.attendance() == 2 || (majority && !member.restored())) {
                    if (mapper.penalizeNoShow(id, member.userId()) == 1) {
                        credit.change(member.userId(), id, Reason.NO_SHOW, -10, now);
                    }
                } else if (member.attendance() == 1) {
                    credit.reward(member.userId(), id, !member.reported(), member.goodReviews(), now);
                }
            }
        }
    }

    @Transactional(readOnly = true)
    public GatheringView detail(Account account, long id) {
        GatheringView view = mapper.detail(id);
        if (view == null) throw new BusinessException(NOT_FOUND);
        if (view.schoolScope == 1 && !view.initiatorSchool.equals(account.schoolCode())) {
            throw new BusinessException(FORBIDDEN);
        }
        view.members = mapper.members(List.of(id), account.id());
        view.presetTags = Tags.read(view.presetTagsJson);
        view.customTags = Tags.read(view.customTagsJson);
        view.creditLevel = reputation.level(view.initiatorId, view.initiatorScore);
        view.feedbackSummary = feedback.summary(id, account.id());
        return view;
    }

    public record PublicCard(long id, String title, String category, LocalDateTime startTime, LocalDateTime endTime,
                             int status, int currentPeople, int maxPeople) {}

    @Transactional(readOnly = true)
    public Page<PublicCard> preview(int page, int size, String category) {
        long offset = Page.offset(page, size);
        LocalDateTime now = LocalDateTime.now(clock);
        return new Page<>(mapper.previewPage(now, category, offset, size), mapper.previewCount(now, category), page, size);
    }

    @Transactional(readOnly = true)
    public PublicCard previewDetail(long id) {
        var card = mapper.preview(id, LocalDateTime.now(clock));
        if (card == null) throw new BusinessException(NOT_FOUND);
        return card;
    }

    record Filter(Long mineId, String school, int scope, String category, Point origin, boolean byDistance, LocalDateTime now) {}

    @Transactional(readOnly = true)
    public Page<GatheringView> square(Account account, int page, int size, String category, int schoolScope,
                                      String sort, BigDecimal lat, BigDecimal lng) {
        if (schoolScope != 1 && schoolScope != 2) throw new BusinessException(VALIDATION, "schoolScope 须为 1 或 2");
        if (!sort.equals("startTime") && !sort.equals("distance") && !sort.equals("recommend")) throw new BusinessException(VALIDATION, "排序方式不正确");
        Point origin = Point.resolve(account.schoolCode(), lat, lng);
        if (origin.lat.abs().compareTo(BigDecimal.valueOf(90)) > 0 || origin.lng.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new BusinessException(VALIDATION, "定位经纬度越界");
        }
        var filter = new Filter(null, account.schoolCode(), schoolScope, category, origin,
                sort.equals("distance"), LocalDateTime.now(clock));
        if (sort.equals("recommend")) return recommendations.recommend(account, filter, page, size);
        return list(filter, page, size);
    }

    @Transactional(readOnly = true)
    public Page<GatheringView> mine(Account account, int page, int size) {
        Point origin = Point.resolve(account.schoolCode(), null, null);
        return list(new Filter(account.id(), account.schoolCode(), 2, null, origin, false, null), page, size);
    }

    private Page<GatheringView> list(Filter filter, int page, int size) {
        var records = mapper.page(filter, Page.offset(page, size), size);
        if (!records.isEmpty()) {
            var ids = records.stream().map(g -> g.id).toList();
            var members = mapper.members(ids, filter.mineId()).stream()
                    .collect(Collectors.groupingBy(GatheringView.Member::gatheringId));
            var scores = mapper.scores(ids).stream().collect(Collectors.toMap(GatheringMapper.UserScore::id, GatheringMapper.UserScore::creditScore));
            for (var view : records) {
                view.members = members.getOrDefault(view.id, List.of());
                view.presetTags = Tags.read(view.presetTagsJson);
                view.customTags = Tags.read(view.customTagsJson);
                view.initiatorScore = scores.getOrDefault(view.initiatorId, 80);
                view.creditLevel = reputation.level(view.initiatorId, view.initiatorScore);
                if (filter.mineId() != null) view.feedbackSummary = feedback.summary(view.id, filter.mineId());
            }
        }
        return new Page<>(records, mapper.count(filter), page, size);
    }
}
