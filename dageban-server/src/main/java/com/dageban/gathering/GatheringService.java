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
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.schoolScope == 1 && !gathering.initiatorSchool.equals(account.schoolCode())) throw new BusinessException(FORBIDDEN);
        if (account.creditScore() < 60) throw new BusinessException(CREDIT_RESTRICTED);
        if (gathering.genderLimit != 0) {
            if (account.verifyLevel() < 2) throw new BusinessException(LEVEL_REQUIRED);
            if (account.gender() != gathering.genderLimit) throw new BusinessException(FORBIDDEN);
        }
        Integer memberStatus = mapper.memberStatus(id, account.id());
        if (memberStatus != null && memberStatus == 1) throw new BusinessException(DUPLICATE);
        if (!force) {
            var conflicts = mapper.conflicts(account.id(), id, gathering.startTime, gathering.endTime);
            if (!conflicts.isEmpty()) throw new BusinessException(TIME_CONFLICT, TIME_CONFLICT.message(), Map.of("conflicts", conflicts));
        }
        if (mapper.increase(id) == 0) throw new BusinessException(INVALID_STATE);
        mapper.upsertMember(id, account.id());
        return detail(account, id);
    }

    @Transactional
    public GatheringView quit(Account account, long id) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId == account.id()) throw new BusinessException(LIMIT_EXCEEDED);
        if (mapper.quitMember(id, account.id()) == 0) throw new BusinessException(DUPLICATE);
        mapper.decrease(id);
        return detail(account, id);
    }

    @Transactional
    public GatheringView cancel(Account account, long id) {
        GatheringView gathering = mapper.lockGathering(id);
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId != account.id()) throw new BusinessException(FORBIDDEN);
        if (mapper.cancel(id, account.id()) == 0) throw new BusinessException(INVALID_STATE);
        mapper.closeRoom(id);
        return detail(account, id);
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void scanStatuses() {
        mapper.scanStatuses();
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
