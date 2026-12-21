package com.dageban.credit;

import com.dageban.common.Page;
import com.dageban.verify.Notifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class CreditService {
    private final CreditMapper mapper;
    private final Notifications notices;

    CreditService(CreditMapper mapper, Notifications notices) {
        this.mapper = mapper;
        this.notices = notices;
    }

    record Log(long id, int changeVal, int balanceAfter, String reasonType, Long refGatheringId,
               String remark, LocalDateTime createdAt) {}

    @Transactional(readOnly = true)
    Page<Log> logs(long userId, int page, int size) {
        return new Page<>(mapper.logs(userId, Page.offset(page, size), size), mapper.count(userId), page, size);
    }

    public enum Reason {
        NO_SHOW("出勤结果：爽约"), LATE_QUIT("临期退出"), INITIATOR_CANCEL("临期取消组局"), COMPLETE("正常完局"), GOOD_REVIEW("收到好评"),
        REPORT_PENALTY("举报成立"), REPORT_REFUND("误标爽约退款"), UNFREEZE_RECOVER("信誉冻结到期恢复");

        private final String title;
        Reason(String title) { this.title = title; }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void change(long userId, long gatheringId, Reason reason, int delta, LocalDateTime now) {
        apply(userId, gatheringId, reason, delta, now, gatheringId);
    }

    public List<Long> expired(LocalDateTime now) {
        return mapper.expired(now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recover(long userId, LocalDateTime now) {
        lockBalance(userId, now);
    }

    private CreditMapper.Balance lockBalance(long userId, LocalDateTime now) {
        var current = mapper.lockScore(userId);
        if (current.frozenUntil() == null || current.frozenUntil().isAfter(now)) return current;
        int score = Math.max(current.score(), 50);
        mapper.update(userId, score, null, current.freezeCount());
        if (score > current.score()) {
            mapper.insertLog(userId, score - current.score(), score, Reason.UNFREEZE_RECOVER, null, now);
            notices.send(userId, "REPUTATION_RECOVERED", "信誉冻结已解除", "信誉冻结到期，信誉分已恢复至 50 分", userId);
        }
        return new CreditMapper.Balance(score, current.freezeCount(), null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reward(long userId, long gatheringId, boolean completed, int goodReviews, LocalDateTime now) {
        boolean high = lockBalance(userId, now).score() >= 100;
        if (completed) change(userId, gatheringId, Reason.COMPLETE, high ? 1 : 2, now);
        if (goodReviews > 0) change(userId, gatheringId, Reason.GOOD_REVIEW, Math.min(goodReviews, high ? 1 : 3), now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void penalize(long userId, Long gatheringId, long reportId, LocalDateTime now) {
        apply(userId, gatheringId, Reason.REPORT_PENALTY, -15, now, reportId);
    }

    private void apply(long userId, Long gatheringId, Reason reason, int delta, LocalDateTime now, long refId) {
        var current = lockBalance(userId, now);
        int balance = Math.max(0, Math.min(120, current.score() + delta));
        int change = balance - current.score();
        int count = current.freezeCount();
        var freeze = current.frozenUntil();
        if (change < 0 && balance < 40 && freeze == null) {
            count++;
            freeze = now.plusDays(count == 1 ? 3 : 7);
        }
        mapper.update(userId, balance, freeze, count);
        mapper.insertLog(userId, change, balance, reason, gatheringId, now);
        notices.send(userId, "ATTENDANCE_PENALTY", reason.title,
                reason.title + "，信誉分变动 " + change + "，当前信誉分 " + balance, refId);
    }
}
