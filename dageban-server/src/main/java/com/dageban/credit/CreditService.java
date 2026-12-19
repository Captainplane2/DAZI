package com.dageban.credit;

import com.dageban.common.Page;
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

    record Log(long id, int changeVal, int balanceAfter, String reasonType, Long refGatheringId,
               String remark, LocalDateTime createdAt) {}

    @Transactional(readOnly = true)
    Page<Log> logs(long userId, int page, int size) {
        return new Page<>(mapper.logs(userId, Page.offset(page, size), size), mapper.count(userId), page, size);
    }

    public enum Reason {
        NO_SHOW("出勤结果：爽约"), LATE_QUIT("临期退出"), INITIATOR_CANCEL("临期取消组局"), COMPLETE("正常完局"), GOOD_REVIEW("收到好评"),
        REPORT_PENALTY("举报成立"), REPORT_REFUND("误标爽约退款");

        private final String title;
        Reason(String title) { this.title = title; }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void change(long userId, long gatheringId, Reason reason, int delta, LocalDateTime now) {
        apply(userId, gatheringId, reason, delta, now, gatheringId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void penalize(long userId, Long gatheringId, long reportId, LocalDateTime now) {
        apply(userId, gatheringId, Reason.REPORT_PENALTY, -15, now, reportId);
    }

    private void apply(long userId, Long gatheringId, Reason reason, int delta, LocalDateTime now, long refId) {
        int score = mapper.lockScore(userId);
        int balance = Math.max(0, Math.min(100, score + delta));
        int change = balance - score;
        mapper.update(userId, balance, change < 0 && balance < 40 ? now.plusDays(7) : null);
        mapper.insertLog(userId, change, balance, reason, gatheringId, now);
        notices.send(userId, "ATTENDANCE_PENALTY", reason.title,
                reason.title + "，信用分变动 " + change + "，当前信用分 " + balance, refId);
    }
}
