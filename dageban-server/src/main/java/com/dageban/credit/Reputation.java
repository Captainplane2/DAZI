package com.dageban.credit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class Reputation {
    private final JdbcTemplate db;
    private final Clock clock;

    public Reputation(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public String level(long userId, int score) {
        if (score < 45) return "POOR";
        if (score < 60) return "LIMITED";
        if (score < 75) return "NORMAL";
        if (score < 100) return "GOOD";
        Activity activity = activity(userId);
        if (score >= 110 && activity.normalCompletions() >= 15
                && activity.active60Days() && !activity.negative90Days()) {
            return "LONG_TERM_EXCELLENT";
        }
        return activity.active60Days() ? "EXCELLENT" : "GOOD";
    }

    public boolean dormant(long userId, int score) {
        return score >= 100 && !activity(userId).active60Days();
    }

    private Activity activity(long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        return db.queryForObject("""
                SELECT COUNT(DISTINCT CASE WHEN reason_type = 'COMPLETE' THEN ref_gathering_id END),
                       MAX(CASE WHEN reason_type = 'COMPLETE' AND created_at >= ? THEN 1 ELSE 0 END),
                       MAX(CASE WHEN reason_type IN ('NO_SHOW', 'REPORT_PENALTY')
                                AND created_at >= ? THEN 1 ELSE 0 END)
                FROM credit_log
                WHERE user_id = ?
                """, (rs, row) -> new Activity(rs.getLong(1), rs.getInt(2) == 1, rs.getInt(3) == 1),
                now.minusDays(60), now.minusDays(90), userId);
    }

    private record Activity(long normalCompletions, boolean active60Days, boolean negative90Days) {}
}
