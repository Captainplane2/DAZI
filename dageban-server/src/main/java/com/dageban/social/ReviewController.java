package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.*;
import com.dageban.gathering.SensitiveWords;
import com.dageban.gathering.Tags;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import static com.dageban.common.ErrorCode.*;

@RestController
@RequestMapping("/api")
public class ReviewController {
    private final JdbcTemplate db;
    private final Clock clock;
    private final SensitiveWords words;
    private final ObjectMapper json;

    private final FeedbackService feedbackService;

    ReviewController(JdbcTemplate db, Clock clock, SensitiveWords words, ObjectMapper json, FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
        this.db = db;
        this.clock = clock;
        this.words = words;
        this.json = json;
    }

    record Review(@Positive long gatheringId, @Positive long toUserId, @Min(1) @Max(5) int rating,
                  @Size(max=20) List<@NotBlank @Size(max=30) String> tags, @Size(max=200) String comment,
                  boolean absent) {}
    record Feedback(@Min(1) @Max(5) int overallScore, @Size(max=5) List<@NotBlank @Size(max=30) String> tags,
                    @Min(-1) @Max(1) Integer tagMatch, @Min(0) @Max(1) Integer wantAgain,
                    @Size(max=200) String comment) {}

    private String checkedTags(List<String> input, String comment) {
        var tags = input == null ? List.<String>of() : input.stream().map(String::strip).distinct().toList();
        if (words.contains(comment, String.join("", tags))) throw new BusinessException(SENSITIVE_WORD);
        return json.valueToTree(tags).toString();
    }

    private LocalDateTime lockWindow(long id, Account account) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        var end = db.query("SELECT status,end_time,credit_settled FROM gathering WHERE id=? FOR UPDATE", (rs,n) -> {
            if (rs.getInt(1) != 4 || rs.getBoolean(3)) throw new BusinessException(TIME_WINDOW);
            return rs.getTimestamp(2).toLocalDateTime();
        }, id).stream().findFirst().orElseThrow(() -> new BusinessException(NOT_FOUND));
        var now = LocalDateTime.now(clock);
        if (now.isBefore(end) || !now.isBefore(end.plusHours(24))) throw new BusinessException(TIME_WINDOW);
        return now;
    }

    @PostMapping("/reviews")
    @Transactional
    public ApiResponse<Void> create(@RequestAttribute Account account, @Valid @RequestBody Review body) {
        long g = body.gatheringId(), to = body.toUserId();
        if (account.id() == to) throw new BusinessException(VALIDATION);
        var tags = checkedTags(body.tags(), body.comment());
        var now = lockWindow(g, account);
        if (db.queryForObject("SELECT COUNT(*) FROM gathering_member WHERE gathering_id=? AND status=1 AND user_id IN (?,?)",
                Integer.class, g, account.id(), to) != 2) throw new BusinessException(FORBIDDEN);
        try {
            db.update("INSERT INTO review(gathering_id,from_user_id,to_user_id,rating,tags_json,comment,created_at,is_absent) VALUES(?,?,?,?,?,?,?,?)",
                    g, account.id(), to, body.rating(), tags, body.comment(), now, body.absent());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(DUPLICATE);
        }
        return ApiResponse.success(null);
    }

    @PostMapping("/gatherings/{id}/feedback")
    @Transactional
    public ApiResponse<Void> submit(@PathVariable long id, @RequestAttribute Account account, @Valid @RequestBody Feedback body) {
        var tags = checkedTags(body.tags(), body.comment());
        var now = lockWindow(id, account);
        if (db.queryForObject("""
                SELECT COUNT(*) FROM gathering_member WHERE gathering_id=? AND user_id=? AND status=1
                AND role=2 AND attendance_status=1
                """, Integer.class, id, account.id()) != 1) throw new BusinessException(FORBIDDEN);
        try {
            db.update("""
                    INSERT INTO gathering_feedback(gathering_id,user_id,overall_score,tags_json,tag_match,want_again,comment,created_at)
                    VALUES(?,?,?,?,?,?,?,?)
                    """, id, account.id(), body.overallScore(), tags, body.tagMatch(), body.wantAgain(), body.comment(), now);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(DUPLICATE);
        }
        return ApiResponse.success(null);
    }

    record Entry(long id, long gatheringId, long toUserId, int rating, List<String> tags,
                 String comment, LocalDateTime createdAt) {}
    record Reviews(List<Entry> records, long total, int page, int size, Map<String,Long> tagCounts) {}
    private static final String PUBLISHED = " FROM review r JOIN gathering g ON g.id=r.gathering_id WHERE g.status=4 AND g.credit_settled=1 AND r.to_user_id=?";

    @GetMapping("/users/{id}/reviews")
    @Transactional(readOnly=true)
    public ApiResponse<Reviews> list(@PathVariable long id, @RequestParam(defaultValue="1") int page,
                                     @RequestParam(defaultValue="20") int size) {
        long offset = Page.offset(page, size);
        if (db.queryForObject("SELECT COUNT(*) FROM `user` WHERE id=?", Integer.class, id) == 0) throw new BusinessException(NOT_FOUND);
        var records = db.query("SELECT r.id,r.gathering_id,r.rating,r.tags_json,r.comment,r.created_at" + PUBLISHED +
                " ORDER BY r.created_at DESC,r.id DESC LIMIT ?,?", (rs,n) -> new Entry(rs.getLong(1), rs.getLong(2), id,
                rs.getInt(3), Tags.read(rs.getString(4)), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), id, offset, size);
        long total = db.queryForObject("SELECT COUNT(*)" + PUBLISHED, Long.class, id);
        return ApiResponse.success(new Reviews(records, total, page, size, tagCounts(id)));
    }

    public Map<String,Long> tagCounts(long id) {
        Map<String,Long> counts = new TreeMap<>();
        db.query("SELECT r.tags_json" + PUBLISHED, rs -> {
            for (var tag : Tags.read(rs.getString(1))) counts.merge(tag, 1L, Long::sum);
        }, id);
        return counts;
    }

    record Comment(int overallScore, List<String> tags, Integer tagMatch, Integer wantAgain, String comment, LocalDateTime createdAt) {}
    record FeedbackPage(Double avgScore, String grade, String gradeLabel, long count, Double wantAgainRate,
                        boolean mySubmitted, boolean visible, List<Comment> records, long total, int page, int size) {}

    @GetMapping("/gatherings/{id}/feedback")
    @Transactional(readOnly=true)
    public ApiResponse<FeedbackPage> feedback(@PathVariable long id, @RequestAttribute Account account,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int size) {
        long offset = Page.offset(page, size);
        var overview = feedbackService.overview(id, account.id());
        var stats = overview.summary();
        if (!stats.visible()) return ApiResponse.success(new FeedbackPage(null,null,null,0,null,stats.mySubmitted(),false,List.of(),0,page,size));
        var records = db.query("""
                SELECT overall_score,tags_json,tag_match,want_again,comment,created_at FROM gathering_feedback
                WHERE gathering_id=? ORDER BY created_at DESC,id DESC LIMIT ?,?
                """, (rs,n) -> new Comment(rs.getInt(1), Tags.read(rs.getString(2)), rs.getObject(3,Integer.class),
                rs.getObject(4,Integer.class), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), id, offset, size);
        return ApiResponse.success(new FeedbackPage(stats.avgScore(),stats.grade(),stats.gradeLabel(),stats.count(),
                overview.wantAgainRate(),stats.mySubmitted(),true,records,stats.count(),page,size));
    }

    public record Recent(long id, String title, String category, LocalDateTime startTime, LocalDateTime endTime,
                         int role, List<String> presetTags, List<String> customTags, int participantCount,
                         String feedbackGrade, String feedbackGradeLabel, int feedbackCount) {}
    public List<Recent> recent(long id, String school) {
        return db.query("""
                SELECT g.id,g.title,g.category,g.start_time,g.end_time,m.role,g.preset_tags_json,g.custom_tags_json,g.current_people,
                  (SELECT AVG(f.overall_score) FROM gathering_feedback f WHERE f.gathering_id=g.id AND g.credit_settled=1),
                  (SELECT COUNT(*) FROM gathering_feedback f WHERE f.gathering_id=g.id AND g.credit_settled=1)
                FROM gathering_member m JOIN gathering g ON g.id=m.gathering_id
                WHERE m.user_id=? AND m.status=1 AND m.attendance_status=1 AND g.status=4
                  AND (g.school_scope=2 OR g.initiator_school=?) ORDER BY g.end_time DESC,g.id DESC LIMIT 5
                """, (rs,n) -> {
            var grade = FeedbackService.Grade.of(rs.getObject(10,Double.class));
            return new Recent(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getTimestamp(4).toLocalDateTime(),
                    rs.getTimestamp(5).toLocalDateTime(),rs.getInt(6),Tags.read(rs.getString(7)),Tags.read(rs.getString(8)),
                    rs.getInt(9),grade == null ? null : grade.name(),grade == null ? null : grade.label,rs.getInt(11));
        },id,school);
    }
}
