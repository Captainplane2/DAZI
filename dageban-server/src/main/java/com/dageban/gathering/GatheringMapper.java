package com.dageban.gathering;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.dageban.gathering.GatheringService.PublicCard;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface GatheringMapper {
    record Publisher(int verifyLevel, int gender, int creditScore, LocalDateTime frozenUntil) {}

    @Select("SELECT verify_level, gender, credit_score, frozen_until FROM `user` WHERE id = #{id} FOR UPDATE")
    Publisher lockPublisher(long id);

    @Update("UPDATE gathering_member SET attendance_status = 0, attendance_at = NULL WHERE gathering_id = #{id} AND attendance_status <> 0")
    void clearAttendance(long id);

    @Select("SELECT COUNT(*) FROM gathering WHERE initiator_id = #{id} AND status IN (1, 2, 3)")
    int activeCount(long id);

    @Insert("""
            INSERT INTO gathering (initiator_id, initiator_school, category, title, description, start_time, end_time,
                free_cancel_minutes, attendance_window_minutes, min_people, max_people, current_people, gender_limit,
                school_scope, cost_type, budget_per_person, poi_id, location_name, address, lat, lng, status, preset_tags_json, custom_tags_json)
            VALUES (#{userId}, #{school}, #{r.category}, #{r.title}, #{r.description}, #{r.startTime}, #{r.endTime},
                #{r.freeCancelMinutes}, #{r.attendanceWindowMinutes}, #{r.minPeople}, #{r.maxPeople}, 1, #{r.genderLimit},
                #{r.schoolScope}, #{r.costType}, #{r.budgetPerPerson}, #{r.poiId}, #{r.locationName}, #{r.address},
                #{point.lat}, #{point.lng}, 1, #{presetTagsJson}, #{customTagsJson})
            """)
    void insert(long userId, String school, PublishRequest r, GatheringService.Point point,
                @Param("presetTagsJson") String presetTagsJson, @Param("customTagsJson") String customTagsJson);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Select("""
            SELECT COUNT(*) FROM gathering_member m JOIN gathering g ON g.id = m.gathering_id
            WHERE m.user_id = #{userId} AND m.role = 2 AND m.status = 1 AND g.status IN (1, 2, 3)
            """)
    int activeParticipations(long userId);

    @Select("""
            SELECT g.id, g.title, g.start_time, g.end_time FROM gathering_member m JOIN gathering g ON g.id = m.gathering_id
            WHERE m.user_id = #{userId} AND m.status = 1 AND g.status IN (1, 2, 3) AND g.id <> #{gatheringId}
              AND g.start_time < #{endTime} AND g.end_time > #{startTime}
            """)
    List<Conflict> conflicts(long userId, long gatheringId, LocalDateTime startTime, LocalDateTime endTime);

    record Conflict(long id, String title, LocalDateTime startTime, LocalDateTime endTime) {}

    @Update("""
            UPDATE gathering_member m JOIN gathering g ON g.id = m.gathering_id
            SET m.attendance_status = #{status}, m.attendance_at = #{now}
            WHERE g.id = #{id} AND (g.status = 3 OR (g.status IN (1, 2) AND #{now} < g.start_time))
              AND m.user_id = #{userId} AND m.status = 1
              AND #{now} >= DATE_SUB(g.start_time, INTERVAL g.attendance_window_minutes MINUTE)
              AND #{now} < LEAST(g.end_time, DATE_ADD(g.start_time, INTERVAL g.attendance_window_minutes MINUTE))
              AND (#{status} = 1 OR #{now} >= g.start_time)
            """)
    int markAttendance(long id, long userId, int status, LocalDateTime now);

    @Update("""
            UPDATE gathering_member m JOIN gathering g ON g.id = m.gathering_id
            SET m.attendance_status = 1, m.attendance_at = #{now}
            WHERE g.id = #{id} AND g.status IN (3, 4) AND m.status = 1 AND m.attendance_status = 0
              AND LEAST(g.end_time, DATE_ADD(g.start_time, INTERVAL g.attendance_window_minutes MINUTE)) <= #{now}
            """)
    int archiveAttendance(long id, LocalDateTime now);

    @Select("SELECT * FROM gathering WHERE id = #{id} FOR UPDATE")
    GatheringView lockGathering(long id);

    @Select("""
            SELECT id, title, category, start_time, end_time, status, current_people, max_people
            FROM gathering
            WHERE id = #{id} AND school_scope = 2 AND status IN (1, 2) AND start_time > #{now}
            """)
    PublicCard preview(long id, LocalDateTime now);

    @Select("""
            <script>
            SELECT id, title, category, start_time, end_time, status, current_people, max_people
            FROM gathering
            WHERE school_scope = 2 AND status IN (1, 2) AND start_time &gt; #{now}
            <if test=\"category != null and category != ''\">AND category = #{category}</if>
            ORDER BY start_time, id LIMIT #{offset}, #{size}
            </script>
            """)
    List<PublicCard> previewPage(LocalDateTime now, String category, long offset, int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM gathering
            WHERE school_scope = 2 AND status IN (1, 2) AND start_time &gt; #{now}
            <if test=\"category != null and category != ''\">AND category = #{category}</if>
            </script>
            """)
    long previewCount(LocalDateTime now, String category);

    @Select("SELECT status FROM gathering_member WHERE gathering_id = #{gatheringId} AND user_id = #{userId}")
    Integer memberStatus(long gatheringId, long userId);

    @Insert("""
            INSERT INTO gathering_member (gathering_id, user_id, role, status) VALUES (#{gatheringId}, #{userId}, 2, 1)
            ON DUPLICATE KEY UPDATE status = 1, canceled_at = NULL, attendance_status = 0, attendance_at = NULL, joined_at = NOW()
            """)
    void upsertMember(long gatheringId, long userId);

    @Update("""
            UPDATE gathering SET status = IF(current_people + 1 >= max_people, 2, 1), current_people = current_people + 1
            WHERE id = #{id} AND status = 1 AND current_people < max_people AND start_time > NOW() AND start_time > #{now}
            """)
    int increase(long id, LocalDateTime now);

    @Update("""
            UPDATE gathering_member SET status = 2, canceled_at = #{now}, attendance_status = 0, attendance_at = NULL
            WHERE gathering_id = #{gatheringId} AND user_id = #{userId} AND role = 2 AND status = 1
            """)
    int quitMember(long gatheringId, long userId, LocalDateTime now);

    @Update("""
            UPDATE gathering SET status = 1, current_people = current_people - 1
            WHERE id = #{id} AND current_people > 1 AND status IN (1,2) AND start_time > NOW() AND start_time > #{now}
            """)
    int decrease(long id, LocalDateTime now);

    @Update("""
            UPDATE gathering SET status = 5 WHERE id = #{id} AND initiator_id = #{userId}
              AND status IN (1,2) AND start_time > NOW() AND start_time > #{now}
            """)
    int cancel(long id, long userId, LocalDateTime now);

    @Update("UPDATE chat_room SET status = #{status}, readonly_at = #{readonlyAt} WHERE gathering_id = #{id}")
    void setRoom(long id, int status, LocalDateTime readonlyAt);

    @Select("""
            SELECT id FROM gathering WHERE status IN (1, 2) AND start_time <= #{now}
            UNION
            SELECT id FROM gathering WHERE status IN (1, 2, 3) AND end_time <= #{now}
            UNION
            SELECT g.id FROM gathering g WHERE g.status IN (3, 4)
              AND LEAST(g.end_time, DATE_ADD(g.start_time, INTERVAL g.attendance_window_minutes MINUTE)) <= #{now}
              AND EXISTS (SELECT 1 FROM gathering_member m WHERE m.gathering_id = g.id AND m.status = 1 AND m.attendance_status = 0)
            UNION
            SELECT gathering_id AS id FROM chat_room WHERE status = 2 AND readonly_at <= #{now}
            UNION
            SELECT id FROM gathering WHERE status = 4 AND credit_settled = 0 AND end_time <= DATE_SUB(#{now}, INTERVAL 24 HOUR)
            ORDER BY id
            """)
    List<Long> dueIds(LocalDateTime now);

    @Update("""
            UPDATE gathering SET credit_settled = 1
            WHERE id = #{id} AND status = 4 AND credit_settled = 0 AND end_time <= DATE_SUB(#{now}, INTERVAL 24 HOUR)
            """)
    int claimSettlement(long id, LocalDateTime now);

    record Settlement(long userId, int attendance, int absentVotes, int goodReviews, boolean reported, boolean restored) {}

    @Select("""
            SELECT m.user_id, m.attendance_status,
                   (SELECT COUNT(*) FROM review v WHERE v.gathering_id = m.gathering_id AND v.to_user_id = m.user_id AND v.is_absent = 1),
                   (SELECT COUNT(*) FROM review v WHERE v.gathering_id = m.gathering_id AND v.to_user_id = m.user_id AND v.rating >= 4),
                   EXISTS (SELECT 1 FROM report r WHERE r.gathering_id = m.gathering_id
                       AND r.target_type IN (1, 2) AND r.target_id = m.user_id AND r.status = 1),
                   EXISTS (SELECT 1 FROM report r WHERE r.gathering_id = m.gathering_id AND r.reporter_id = m.user_id
                       AND r.target_type = 2 AND r.status = 1 AND r.handled_at = m.attendance_at)
            FROM gathering_member m WHERE m.gathering_id = #{id} AND m.status = 1 ORDER BY m.user_id
            """)
    List<Settlement> settlement(long id);

    @Update("""
            UPDATE gathering_member SET attendance_status = 2, no_show_penalized = 1
            WHERE gathering_id = #{id} AND user_id = #{userId} AND status = 1 AND no_show_penalized = 0
            """)
    int penalizeNoShow(long id, long userId);

    @Update("UPDATE gathering SET status = #{status} WHERE id = #{id}")
    void setStatus(long id, int status);

    @Update("UPDATE chat_room SET status = 3 WHERE gathering_id = #{id} AND status = 2 AND readonly_at <= #{now}")
    int makeRoomReadOnly(long id, LocalDateTime now);

    // 扫描可能已建立一致性读快照，通知名单必须使用当前读。
    @Select("SELECT user_id FROM gathering_member WHERE gathering_id = #{id} AND status = 1 FOR UPDATE")
    List<Long> activeMembers(long id);

    @Insert("INSERT INTO gathering_member (gathering_id, user_id, role, status) VALUES (#{id}, #{userId}, 1, 1)")
    void addHost(long id, long userId);

    @Insert("INSERT INTO chat_room (gathering_id, status) VALUES (#{id}, 1)")
    void openRoom(long id);

    @Select("""
            SELECT g.*, r.status AS room_status, u.credit_score AS initiator_score
            FROM gathering g JOIN chat_room r ON r.gathering_id = g.id JOIN `user` u ON u.id = g.initiator_id
            WHERE g.id = #{id}
            """)
    GatheringView detail(long id);

    String FILTER = """
            FROM gathering g JOIN chat_room r ON r.gathering_id = g.id
            <choose>
              <when test="q.mineId != null">
                JOIN gathering_member mine ON mine.gathering_id = g.id AND mine.user_id = #{q.mineId} AND mine.status = 1
              </when>
              <otherwise>
                WHERE g.status IN (1, 2) AND g.start_time &gt; #{q.now}
                  AND (g.initiator_school = #{q.school} OR (#{q.scope} = 2 AND g.school_scope = 2))
                <if test="q.category != null and q.category != ''">AND g.category = #{q.category}</if>
              </otherwise>
            </choose>
            """;

    @Select("<script>SELECT COUNT(*) " + FILTER + "</script>")
    long count(@Param("q") GatheringService.Filter q);

    @Select("""
            <script>
            SELECT g.*, r.status AS room_status,
              ROUND(12742000 * ASIN(SQRT(LEAST(1,
                POW(SIN(RADIANS(g.lat - #{q.origin.lat}) / 2), 2) + COS(RADIANS(#{q.origin.lat})) * COS(RADIANS(g.lat))
                * POW(SIN(RADIANS(g.lng - #{q.origin.lng}) / 2), 2))))) AS distance_meters
            """ + FILTER + """
            ORDER BY <if test="q.byDistance">distance_meters,</if> g.start_time, g.id
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<GatheringView> page(GatheringService.Filter q, long offset, int size);

    @Select("<script>SELECT id,credit_score FROM `user` WHERE id IN (SELECT DISTINCT initiator_id FROM gathering WHERE id IN <foreach collection=\"list\" item=\"id\" open=\"(\" separator=\",\" close=\")\">#{id}</foreach>)</script>")
    List<UserScore> scores(@Param("list") List<Long> ids);
    record UserScore(long id, int creditScore) {}

    @Select("""
            <script>
            SELECT m.gathering_id, m.user_id, m.role, u.nickname, u.avatar, u.school_code, u.verify_level, u.gender,
                   IF(g.initiator_id = #{viewer} OR m.user_id = #{viewer}, m.attendance_status, NULL) AS attendance_status,
                   IF(g.initiator_id = #{viewer} OR m.user_id = #{viewer}, m.attendance_at, NULL) AS attendance_at
            FROM gathering_member m JOIN `user` u ON u.id = m.user_id JOIN gathering g ON g.id = m.gathering_id
            WHERE m.status = 1 AND m.gathering_id IN
            <foreach collection="list" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY m.role, m.id
            </script>
            """)
    List<GatheringView.Member> members(@Param("list") List<Long> ids, @Param("viewer") Long viewer);
}
