package com.dageban.social;

import com.dageban.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import static com.dageban.common.ErrorCode.*;

@Service
public class FeedbackService {
    private final JdbcTemplate db;

    public FeedbackService(JdbcTemplate db) { this.db = db; }

    public record Summary(Double avgScore, String grade, String gradeLabel, long count,
                          boolean mySubmitted, boolean visible) {}
    record Overview(Summary summary, Double wantAgainRate) {}

    enum Grade {
        EXCELLENT("非常精彩"), GREAT("好评如潮"), GOOD("体验不错"), MIXED("褒贬不一");
        final String label;
        Grade(String label) { this.label = label; }
        static Grade of(Double score) {
            if (score == null) return null;
            return score >= 4.7 ? EXCELLENT : score >= 4 ? GREAT : score >= 3 ? GOOD : MIXED;
        }
    }

    public Summary summary(long gatheringId, long viewerId) {
        return overview(gatheringId, viewerId).summary();
    }

    Overview overview(long gatheringId, long viewerId) {
        return db.query("""
                SELECT g.school_scope=2 OR g.initiator_school=u.school_code,
                       g.status=4 AND g.credit_settled=1,
                       EXISTS(SELECT 1 FROM gathering_feedback mine WHERE mine.gathering_id=g.id AND mine.user_id=u.id),
                       AVG(f.overall_score),COUNT(f.id),AVG(f.want_again)
                FROM gathering g JOIN `user` u ON u.id=?
                LEFT JOIN gathering_feedback f ON f.gathering_id=g.id AND g.status=4 AND g.credit_settled=1
                WHERE g.id=? GROUP BY g.id,u.id,g.school_scope,g.initiator_school,u.school_code,g.status,g.credit_settled
                """, (rs,n) -> {
            if (!rs.getBoolean(1)) throw new BusinessException(FORBIDDEN);
            Double average = rs.getObject(4, Double.class);
            var grade = Grade.of(average);
            var summary = new Summary(average, grade == null ? null : grade.name(), grade == null ? null : grade.label,
                    rs.getLong(5), rs.getBoolean(3), rs.getBoolean(2));
            return new Overview(summary, rs.getObject(6, Double.class));
        }, viewerId, gatheringId).stream().findFirst().orElseThrow(() -> new BusinessException(NOT_FOUND));
    }
}
