package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.BusinessException;
import com.dageban.common.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.dageban.common.ErrorCode.*;

@Service
class GatheringService {
    private final GatheringMapper mapper;

    private final Clock clock;
    private final SensitiveWords sensitiveWords;

    GatheringService(GatheringMapper mapper, Clock clock, SensitiveWords sensitiveWords) {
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
        sensitiveWords.requireClean(request.title(), request.description());
        LocalDateTime now = LocalDateTime.now(clock);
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
        mapper.insert(account.id(), account.schoolCode(), request, point);
        long id = mapper.insertedId();
        mapper.addHost(id, account.id());
        mapper.openRoom(id);
        return detail(account, id);
    }

    @Transactional
    public GatheringView join(Account account, long id, boolean force) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        // 先锁用户再读取参与数，防止同一用户并发报名不同组局时突破上限。
        var user = mapper.lockPublisher(account.id());
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.schoolScope == 1 && !gathering.initiatorSchool.equals(account.schoolCode())) throw new BusinessException(FORBIDDEN);
        LocalDateTime now = LocalDateTime.now(clock);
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
        if (gathering.currentPeople + 1 == gathering.maxPeople) mapper.setRoom(id, 2, null);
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
        if (gathering.status == 2) mapper.setRoom(id, 1, null);
        return detail(account, id);
    }

    @Transactional
    public GatheringView cancel(Account account, long id) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId != account.id()) throw new BusinessException(FORBIDDEN);
        LocalDateTime now = LocalDateTime.now(clock);
        if (mapper.cancel(id, account.id(), now) == 0) throw new BusinessException(INVALID_STATE);
        mapper.setRoom(id, 3, now);
        return detail(account, id);
    }

    @Scheduled(fixedDelayString = "${gathering.scan-delay-ms:60000}")
    @Transactional
    public void scanStatuses() {
        LocalDateTime now = LocalDateTime.now(clock);
        // 候选查询不加锁，按主键升序锁定并复核，避免与报名反向争用状态索引。
        for (long id : mapper.dueIds(now)) {
            scanGathering(id, now);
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
                return;
            }
            status = 3;
            mapper.setStatus(id, status);
            mapper.setRoom(id, 2, null);
        }
        // 补扫可能跨过开局、结束和只读三个时点，按原结束时间计算期限。
        if (status == 3 && !gathering.endTime.isAfter(now)) {
            mapper.setStatus(id, 4);
            LocalDateTime readonlyAt = gathering.endTime.plusHours(24);
            mapper.setRoom(id, readonlyAt.isAfter(now) ? 2 : 3, readonlyAt);
        } else if (status == 4) {
            mapper.makeRoomReadOnly(id, now);
        }
    }

    @Transactional(readOnly = true)
    public GatheringView detail(Account account, long id) {
        GatheringView view = mapper.detail(id);
        if (view == null) throw new BusinessException(NOT_FOUND);
        if (view.schoolScope == 1 && !view.initiatorSchool.equals(account.schoolCode())) {
            throw new BusinessException(FORBIDDEN);
        }
        view.members = mapper.members(List.of(id));
        return view;
    }

    record Filter(Long mineId, String school, int scope, String category, Point origin, boolean byDistance, LocalDateTime now) {}

    @Transactional(readOnly = true)
    public Page<GatheringView> square(Account account, int page, int size, String category, int schoolScope,
                                      String sort, BigDecimal lat, BigDecimal lng) {
        if (schoolScope != 1 && schoolScope != 2) throw new BusinessException(VALIDATION, "schoolScope 须为 1 或 2");
        if (!sort.equals("startTime") && !sort.equals("distance")) throw new BusinessException(VALIDATION, "排序方式不正确");
        Point origin = Point.resolve(account.schoolCode(), lat, lng);
        if (origin.lat.abs().compareTo(BigDecimal.valueOf(90)) > 0 || origin.lng.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new BusinessException(VALIDATION, "定位经纬度越界");
        }
        return list(new Filter(null, account.schoolCode(), schoolScope, category, origin,
                sort.equals("distance"), LocalDateTime.now(clock)), page, size);
    }

    @Transactional(readOnly = true)
    public Page<GatheringView> mine(Account account, int page, int size) {
        Point origin = Point.resolve(account.schoolCode(), null, null);
        return list(new Filter(account.id(), account.schoolCode(), 2, null, origin, false, null), page, size);
    }

    private Page<GatheringView> list(Filter filter, int page, int size) {
        var records = mapper.page(filter, Page.offset(page, size), size);
        if (!records.isEmpty()) {
            var members = mapper.members(records.stream().map(g -> g.id).toList()).stream()
                    .collect(Collectors.groupingBy(GatheringView.Member::gatheringId));
            for (var view : records) view.members = members.getOrDefault(view.id, List.of());
        }
        return new Page<>(records, mapper.count(filter), page, size);
    }
}
