package com.dageban.report;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.*;
import com.dageban.credit.CreditService;
import com.dageban.gathering.SensitiveWords;
import com.dageban.verify.Notifications;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import static com.dageban.common.ErrorCode.*;

@RestController
@RequestMapping("/api")
public class ReportController {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final SensitiveWords words;
    private final CreditService credit;
    private final Notifications notices;
    private final Clock clock;

    ReportController(JdbcTemplate db, ObjectMapper json, SensitiveWords words, CreditService credit,
                     Notifications notices, Clock clock) {
        this.db = db;
        this.json = json;
        this.words = words;
        this.credit = credit;
        this.notices = notices;
        this.clock = clock;
    }

    record Claim(@Min(1) @Max(4) int targetType, @Positive long targetId, @Positive Long gatheringId,
                 @NotBlank @Size(max=300) String reason,
                 @Size(max=9) List<@NotNull @Pattern(regexp="/uploads/\\d{4}/(?:0[1-9]|1[012])/[a-f0-9-]{36}\\.(?:jpg|jpeg|png|webp)") String> evidenceImgs) {}
    record Decision(@Min(1) @Max(2) int status, @NotBlank @Size(max=200) String adminRemark, boolean wrongNoShow) {}
    record Report(long id, long reporterId, int targetType, long targetId, Long gatheringId, String reason,
                  JsonNode evidenceImgs, int status, Long adminId, String adminRemark, LocalDateTime handledAt, LocalDateTime createdAt) {}
    record Target(long user, Long gathering) {}
    record Context(Report report, Map<String,Object> gathering, List<Map<String,Object>> messages) {}

    private JsonNode parse(String data) {
        if (data == null) return null;
        try { return json.readTree(data); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private final RowMapper<Report> row = (rs,n) -> new Report(rs.getLong("id"),rs.getLong("reporter_id"),
            rs.getInt("target_type"),rs.getLong("target_id"),rs.getObject("gathering_id",Long.class),rs.getString("reason"),
            parse(rs.getString("evidence_imgs")),rs.getInt("status"),rs.getObject("admin_id",Long.class),rs.getString("admin_remark"),
            rs.getObject("handled_at",LocalDateTime.class),rs.getObject("created_at",LocalDateTime.class));

    private <T> T one(String sql, RowMapper<T> mapper, Object... params) {
        return db.query(sql, mapper, params).stream().findFirst().orElseThrow(() -> new BusinessException(NOT_FOUND));
    }

    private long lockGathering(long id) {
        return one("SELECT initiator_id FROM gathering WHERE id=? FOR UPDATE", (rs,n) -> rs.getLong(1), id);
    }

    private Target resolve(int type, long id, Long g, boolean creating) {
        if (type <= 2) {
            if (g == null) throw new BusinessException(VALIDATION);
            return new Target(id, g);
        }
        String sql = type == 3 ? "SELECT author_id,gathering_id FROM post WHERE id=?" + (creating ? " AND status=1 FOR UPDATE" : "") : """
                SELECT c.sender_id,r.gathering_id FROM chat_message c JOIN chat_room r ON r.id=c.room_id
                WHERE c.id=? AND c.sender_id>0
                """;
        Target target = one(sql, (rs,n) -> new Target(rs.getLong(1),rs.getObject(2,Long.class)),id);
        if ((g != null || !creating) && !Objects.equals(g,target.gathering())) throw new BusinessException(FORBIDDEN);
        return target;
    }

    @PostMapping("/reports")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public ApiResponse<Map<String,Long>> create(@RequestAttribute Account account, @Valid @RequestBody Claim body) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        if (words.contains(body.reason())) throw new BusinessException(SENSITIVE_WORD);
        long reporter = account.id(), id = body.targetId();
        int type = body.targetType();
        Target target = resolve(type,id,body.gatheringId(),true);
        Long g = target.gathering();
        if (reporter == target.user()) throw new BusinessException(VALIDATION);
        // 帖子按帖子行串行，其余目标按局串行；等待后重新查重。
        if (type != 3) {
            long host = lockGathering(g);
            if (db.queryForObject("SELECT COUNT(*) FROM gathering_member WHERE gathering_id=? AND user_id=? AND status=1",
                    Integer.class,g,reporter) != 1) throw new BusinessException(FORBIDDEN);
            if (type <= 2) {
                int role = one("SELECT role FROM gathering_member WHERE gathering_id=? AND user_id=? AND status=1",
                        (rs,n) -> rs.getInt(1),g,id);
                if (role != 3-type || (type == 2) != (id == host)) throw new BusinessException(VALIDATION);
            }
        }
        if (db.queryForObject("SELECT COUNT(*) FROM report WHERE reporter_id=? AND target_type=? AND target_id=? AND gathering_id <=> ?",
                Long.class,reporter,type,id,g) > 0) throw new BusinessException(DUPLICATE);
        db.update("INSERT INTO report(reporter_id,target_type,target_id,gathering_id,reason,evidence_imgs,created_at) VALUES(?,?,?,?,?,?,?)",
                reporter,type,id,g,body.reason().strip(),json.valueToTree(body.evidenceImgs()==null ? List.of() : body.evidenceImgs()).toString(),LocalDateTime.now(clock));
        return ApiResponse.success(Map.of("id", db.queryForObject("SELECT LAST_INSERT_ID()",Long.class)));
    }

    @GetMapping("/admin/reports")
    @Transactional(readOnly=true)
    public ApiResponse<Page<Report>> list(@RequestParam(required=false) Integer status,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int size) {
        if (status != null && (status < 0 || status > 2)) throw new BusinessException(VALIDATION);
        String filter = " FROM report WHERE (? IS NULL OR status=?)";
        var records = db.query("SELECT *" + filter + " ORDER BY created_at DESC,id DESC LIMIT ?,?",row,status,status,Page.offset(page,size),size);
        return ApiResponse.success(new Page<>(records, db.queryForObject("SELECT COUNT(*)" + filter,Long.class,status,status),page,size));
    }

    @GetMapping("/admin/reports/{id}/context")
    @Transactional(readOnly=true)
    public ApiResponse<Context> context(@PathVariable long id) {
        Report report = one("SELECT * FROM report WHERE id=?",row,id);
        Long g = report.gatheringId();
        if (g == null) return ApiResponse.success(new Context(report,null,List.of()));
        var gathering = db.queryForMap("""
                SELECT id,initiator_id AS initiatorId,title,category,description,status,start_time AS startTime,
                       end_time AS endTime,location_name AS locationName,lat,lng FROM gathering WHERE id=?
                """,g);
        var messages = db.queryForList("""
                SELECT c.id,c.room_id AS roomId,c.sender_id AS senderId,u.nickname AS senderNickname,u.avatar AS senderAvatar,
                       c.role_tag AS roleTag,c.msg_type AS msgType,c.content,c.extra_json AS extra,c.created_at AS createdAt,
                       c.is_recalled AS recalled,c.recalled_by AS recalledBy,c.recalled_at AS recalledAt
                FROM chat_room r JOIN chat_message c ON c.room_id=r.id LEFT JOIN `user` u ON u.id=c.sender_id
                WHERE r.gathering_id=? ORDER BY c.id
                """,g);
        messages.forEach(m -> m.computeIfPresent("extra", (key,value) -> parse(value.toString())));
        return ApiResponse.success(new Context(report,gathering,messages));
    }

    private int restore(Report report, long host, LocalDateTime now) {
        long g = report.gatheringId(), user = report.reporterId();
        if (host != report.targetId()) throw new BusinessException(INVALID_STATE);
        int changed = db.update("""
                UPDATE gathering_member SET attendance_status=1,attendance_at=?,no_show_penalized=0
                WHERE gathering_id=? AND user_id=? AND status=1 AND role=2 AND attendance_status=2
                """,now,g,user);
        if (changed != 1) throw new BusinessException(INVALID_STATE);
        int amount = db.queryForObject("""
                SELECT CASE WHEN COUNT(*)=1 AND MIN(reason_type)='NO_SHOW' THEN -MIN(change_val) ELSE 0 END
                FROM credit_log WHERE user_id=? AND ref_gathering_id=? AND reason_type IN ('NO_SHOW','REPORT_REFUND')
                """,Integer.class,user,g);
        if (amount < 0 || amount > 10) throw new BusinessException(INVALID_STATE);
        return amount;
    }

    @PutMapping("/admin/reports/{id}/handle")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public ApiResponse<Void> handle(@PathVariable long id, @RequestAttribute Account account, @Valid @RequestBody Decision body) {
        Report report = one("SELECT * FROM report WHERE id=?",row,id);
        Long g = report.gatheringId();
        long host = g == null ? 0 : lockGathering(g);
        if (body.wrongNoShow() && (body.status()!=1 || report.targetType()!=2 || g==null)) throw new BusinessException(VALIDATION);
        LocalDateTime now = LocalDateTime.now(clock);
        if (db.update("UPDATE report SET status=?,admin_id=?,admin_remark=?,handled_at=? WHERE id=? AND status=0",
                body.status(),account.id(),body.adminRemark().strip(),now,id) != 1) throw new BusinessException(INVALID_STATE);
        if (body.status()==1) {
            long responsible = resolve(report.targetType(),report.targetId(),g,false).user();
            int refund = body.wrongNoShow() ? restore(report,host,now) : 0;
            // 局、工单、出勤行之后按用户编号升序锁分，与批量完局结算一致。
            long user = report.reporterId();
            if (refund>0 && user<responsible) credit.change(user,g,CreditService.Reason.REPORT_REFUND,refund,now);
            credit.penalize(responsible,g,id,now);
            if (refund>0 && user>responsible) credit.change(user,g,CreditService.Reason.REPORT_REFUND,refund,now);
        }
        notices.send(report.reporterId(),"REPORT_RESULT","举报处理结果",
                (body.status()==1 ? "核实成立：" : "驳回：") + body.adminRemark(),id);
        return ApiResponse.success(null);
    }
}
