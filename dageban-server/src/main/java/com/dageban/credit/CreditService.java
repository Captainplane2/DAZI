package com.dageban.credit;

import com.dageban.verify.Notifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class CreditService {
    private final CreditMapper mapper;
    private final Notifications notices;

    CreditService(CreditMapper mapper, Notifications notices) {
        this.mapper = mapper;
        this.notices = notices;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void penalizeNoShow(long userId, long gatheringId, LocalDateTime now) {
        int score = mapper.lockScore(userId);
        int balance = Math.max(0, score - 10);
        int change = balance - score;
        mapper.update(userId, balance, change < 0 && balance < 40 ? now.plusDays(7) : null);
        mapper.logNoShow(userId, change, balance, gatheringId, now);
        notices.send(userId, "ATTENDANCE_PENALTY", "出勤结果：爽约",
                "本局被标记为爽约，扣除信用分 " + (-change) + "，当前信用分 " + balance, gatheringId);
    }
}
