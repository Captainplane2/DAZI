package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.*;
import com.dageban.credit.CreditService;
import com.dageban.gathering.SensitiveWords;
import com.fasterxml.jackson.databind.JsonNode;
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
    private final CreditService credit;
    private final Clock clock;
    private final SensitiveWords words;
    private final ObjectMapper json;

    ReviewController(JdbcTemplate db, CreditService credit, Clock clock, SensitiveWords words, ObjectMapper json) {
        this.db = db;
        this.credit = credit;
        this.clock = clock;
        this.words = words;
        this.json = json;
    }

    record Review(@Positive long gatheringId, @Positive long toUserId, @Min(1) @Max(3) int rating,
                  @Size(max=20) List<@NotBlank @Size(max=30) String> tags, @Size(max=200) String comment) {}

    @PostMapping("/reviews")
    @Transactional
    public ApiResponse<Void> create(@RequestAttribute Account account, @Valid @RequestBody Review body) {
        long g = body.gatheringId(), to = body.toUserId();
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        if (account.id() == to) throw new BusinessException(VALIDATION);
        var tags = body.tags() == null ? List.<String>of() : body.tags().stream().map(String::strip).distinct().toList();
        if (words.contains(body.comment(), String.join("", tags))) throw new BusinessException(SENSITIVE_WORD);
        // 先锁局再读取同局好评数，避免并发评价突破上限。
        var end = db.query("SELECT status,end_time FROM gathering WHERE id=? FOR UPDATE", (rs, n) -> {
            if (rs.getInt(1) != 4) throw new BusinessException(TIME_WINDOW);
            return rs.getTimestamp(2).toLocalDateTime();
        }, g).stream().findFirst().orElseThrow(() -> new BusinessException(NOT_FOUND));
        var now = LocalDateTime.now(clock);
        if (now.isBefore(end) || now.isAfter(end.plusHours(48))) throw new BusinessException(TIME_WINDOW);
        if (db.queryForObject("SELECT COUNT(*) FROM gathering_member WHERE gathering_id=? AND status=1 AND user_id IN (?,?)",
                Integer.class, g, account.id(), to) != 2) throw new BusinessException(FORBIDDEN);
        try {
            db.update("INSERT INTO review(gathering_id,from_user_id,to_user_id,rating,tags_json,comment,created_at) VALUES(?,?,?,?,?,?,?)",
                    g, account.id(), to, body.rating(), json.valueToTree(tags).toString(), body.comment(), now);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(DUPLICATE);
        }
        if (body.rating() == 1 && db.queryForObject("SELECT COUNT(*) FROM review WHERE gathering_id=? AND to_user_id=? AND rating=1",
                Long.class, g, to) <= 3) credit.change(to, g, CreditService.Reason.GOOD_REVIEW, 1, now);
        return ApiResponse.success(null);
    }

    private JsonNode tags(String source) {
        if (source == null) return json.createArrayNode();
        try { return json.readTree(source); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    record Entry(long id, long gatheringId, long fromUserId, long toUserId, int rating, JsonNode tags,
                 String comment, LocalDateTime createdAt) {}
    record Reviews(List<Entry> records, long total, int page, int size, Map<String,Long> tagCounts) {}

    @GetMapping("/users/{id}/reviews")
    @Transactional(readOnly=true)
    public ApiResponse<Reviews> list(@PathVariable long id, @RequestParam(defaultValue="1") int page,
                                     @RequestParam(defaultValue="20") int size) {
        long offset = Page.offset(page, size);
        if (db.queryForObject("SELECT COUNT(*) FROM `user` WHERE id=?", Integer.class, id) == 0) throw new BusinessException(NOT_FOUND);
        var records = db.query("""
                SELECT id,gathering_id,from_user_id,rating,tags_json,comment,created_at FROM review
                WHERE to_user_id=? ORDER BY created_at DESC,id DESC LIMIT ?,?
                """, (rs,n) -> new Entry(rs.getLong(1), rs.getLong(2), rs.getLong(3), id, rs.getInt(4),
                tags(rs.getString(5)), rs.getString(6), rs.getTimestamp(7).toLocalDateTime()), id, offset, size);
        long total = db.queryForObject("SELECT COUNT(*) FROM review WHERE to_user_id=?", Long.class, id);
        return ApiResponse.success(new Reviews(records, total, page, size, tagCounts(id)));
    }

    public Map<String,Long> tagCounts(long id) {
        Map<String,Long> counts = new TreeMap<>();
        db.query("SELECT tags_json FROM review WHERE to_user_id=? AND tags_json IS NOT NULL", rs -> {
            for (var tag : tags(rs.getString(1))) counts.merge(tag.asText(), 1L, Long::sum);
        }, id);
        return counts;
    }
}
