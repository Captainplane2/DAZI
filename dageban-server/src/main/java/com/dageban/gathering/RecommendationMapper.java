package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.gathering.GatheringService.Filter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface RecommendationMapper {
    String IDS = "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>";

    record Track(long id, long completed, boolean fresh, boolean penalty) {}
    @Select("""
            <script>SELECT user_id AS id,COUNT(DISTINCT CASE WHEN reason_type='COMPLETE' THEN ref_gathering_id END) AS completed,
              MAX(reason_type='COMPLETE' AND created_at>=DATE_SUB(#{now},INTERVAL 60 DAY)) AS fresh,
              MAX(reason_type IN ('NO_SHOW','REPORT_PENALTY') AND created_at>=DATE_SUB(#{now},INTERVAL 90 DAY)) AS penalty
            FROM credit_log WHERE user_id IN
            """ + IDS + " GROUP BY user_id</script>")
    List<Track> trackRecords(List<Long> ids, LocalDateTime now);

    @Select("SELECT preset_tags_json FROM `user` WHERE id=#{id}")
    String presets(long id);

    @Select("SELECT COUNT(*) FROM `user` WHERE id=#{id} AND frozen_until>#{now}")
    boolean frozen(long id, LocalDateTime now);

    record History(long userId, String tags, String category, LocalDateTime ended, double feedback) {}

    // 按用户分批读最近 20 局。未公开评价只用于本人画像，不能改变其他人看到的推荐。
    @Select("""
            <script>
            SELECT m.user_id, g.preset_tags_json AS tags, g.category, g.end_time AS ended,
              CASE WHEN m.status=2 OR m.attendance_status=2 THEN -0.30
                   WHEN f.id IS NOT NULL THEN LEAST(1,(f.overall_score-3)/2.0 + IF(f.want_again=1,0.2,0))
                       * IF(f.overall_score &lt; 3 AND f.tag_match=-1,0.5,1)
                   ELSE COALESCE((SELECT AVG(CASE WHEN v.rating>=4 THEN 0.45 WHEN v.rating&lt;=2 THEN -0.25 ELSE 0 END)
                       FROM review v WHERE v.gathering_id=g.id AND v.from_user_id=m.user_id),0.25) END AS feedback
            FROM gathering_member m JOIN gathering g ON g.id=m.gathering_id
            LEFT JOIN gathering_feedback f ON f.gathering_id=g.id AND f.user_id=m.user_id
            WHERE m.user_id IN
            """ + IDS + """
              AND g.status=4 AND g.end_time BETWEEN DATE_SUB(#{now}, INTERVAL 90 DAY) AND #{now}
              AND (g.credit_settled=1 OR m.user_id=#{viewer})
              AND ((m.status=1 AND m.attendance_status IN (1,2)) OR (m.status=2 AND EXISTS
                   (SELECT 1 FROM credit_log l WHERE l.user_id=m.user_id AND l.reason_type='LATE_QUIT' AND l.ref_gathering_id=g.id)))
              AND (SELECT COUNT(*) FROM gathering_member n JOIN gathering h ON h.id=n.gathering_id
                   WHERE n.user_id=m.user_id AND h.status=4 AND h.end_time &lt;= #{now}
                   AND (h.credit_settled=1 OR n.user_id=#{viewer})
                   AND (h.end_time>g.end_time OR (h.end_time=g.end_time AND h.id>g.id))
                   AND ((n.status=1 AND n.attendance_status IN (1,2)) OR (n.status=2 AND EXISTS
                       (SELECT 1 FROM credit_log l WHERE l.user_id=n.user_id AND l.reason_type='LATE_QUIT' AND l.ref_gathering_id=h.id)))) &lt; 20
            </script>
            """)
    List<History> history(List<Long> ids, long viewer, LocalDateTime now);

    String FRIEND = """
            EXISTS (SELECT 1 FROM friendship x WHERE x.status=1 AND
                ((x.user_id=#{a.id} AND x.friend_id=u.id) OR (x.friend_id=#{a.id} AND x.user_id=u.id)))
            """;
    String SAFE = """
            AND NOT EXISTS (SELECT 1 FROM review v JOIN gathering t ON t.id=v.gathering_id
                WHERE t.credit_settled=1 AND v.rating<=2 AND
                ((v.from_user_id=#{a.id} AND v.to_user_id=u.id) OR (v.to_user_id=#{a.id} AND v.from_user_id=u.id)))
            AND NOT EXISTS (SELECT 1 FROM report p
                LEFT JOIN post s ON p.target_type=3 AND s.id=p.target_id
                LEFT JOIN chat_message c ON p.target_type=4 AND c.id=p.target_id
                WHERE (p.reporter_id=#{a.id} AND COALESCE(s.author_id,c.sender_id,p.target_id)=u.id)
                   OR (p.reporter_id=u.id AND COALESCE(s.author_id,c.sender_id,p.target_id)=#{a.id}))
            """;
    String VISIBLE = """
            g.status=1 AND g.current_people<g.max_people AND g.start_time>#{q.now}
            AND (g.initiator_school=#{a.schoolCode} OR (#{q.scope}=2 AND g.school_scope=2))
            AND (g.gender_limit=0 OR (#{a.verifyLevel}>=2 AND g.gender_limit=#{a.gender}))
            AND NOT EXISTS (SELECT 1 FROM gathering_block b WHERE b.gathering_id=g.id AND b.user_id=#{a.id})
            """;
    String GAMES = """
            FROM gathering g JOIN chat_room r ON r.gathering_id=g.id JOIN `user` u ON u.id=g.initiator_id
            WHERE g.id>#{after} AND u.id<>#{a.id} AND u.status=1
            AND (#{q.category} IS NULL OR #{q.category}='' OR g.category=#{q.category}) AND
            """ + VISIBLE + """
            AND NOT EXISTS (SELECT 1 FROM gathering_member m WHERE m.gathering_id=g.id AND m.user_id=#{a.id} AND m.status=1)
            """ + SAFE + " ORDER BY g.id LIMIT 256";

    record Document(long id, String tags) {}
    @Select("SELECT g.id,g.preset_tags_json AS tags " + GAMES)
    List<Document> documents(Account a, Filter q, long after);

    @Select("""
            SELECT g.*,r.status AS room_status,u.credit_score AS initiator_score,
                ROUND(12742000 * ASIN(SQRT(LEAST(1, POW(SIN(RADIANS(g.lat-#{q.origin.lat})/2),2)
                + COS(RADIANS(#{q.origin.lat}))*COS(RADIANS(g.lat))*POW(SIN(RADIANS(g.lng-#{q.origin.lng})/2),2))))) AS distance_meters,
                EXISTS (SELECT 1 FROM gathering_member m JOIN gathering t ON t.id=m.gathering_id
                  WHERE m.user_id=#{a.id} AND m.status=1 AND t.status IN (1,2,3)
                  AND t.start_time<g.end_time AND t.end_time>g.start_time) AS time_conflict
            """ + GAMES)
    List<GatheringView> games(Account a, Filter q, long after);

    record Quality(long host, double rating) {}
    @Select("""
            <script>SELECT g.initiator_id AS host,(SUM(f.overall_score)+3*3.8)/(COUNT(*)+3)/5 AS rating
            FROM gathering g JOIN gathering_feedback f ON f.gathering_id=g.id
            WHERE g.credit_settled=1 AND g.initiator_id IN
            """ + IDS + " GROUP BY g.initiator_id</script>")
    List<Quality> quality(List<Long> ids);

    String POSITIVE = """
            EXISTS (SELECT 1 FROM review v JOIN gathering t ON t.id=v.gathering_id WHERE t.credit_settled=1
                AND v.rating>=4 AND ((v.from_user_id=#{a.id} AND v.to_user_id=u.id) OR (v.to_user_id=#{a.id} AND v.from_user_id=u.id)))
            """;
    @Select("<script>SELECT DISTINCT m.gathering_id FROM gathering_member m JOIN `user` u ON u.id=m.user_id "
            + "WHERE m.status=1 AND m.gathering_id IN " + IDS + " AND (" + FRIEND + " OR " + POSITIVE + ")</script>")
    List<Long> affinity(Account a, List<Long> ids);

    record Person(long id, String nickname, String avatar, String school, int score, String tags,
                  boolean positive, int praise, boolean active) {}
    @Select("""
            SELECT u.id,u.nickname,u.avatar,u.school_code AS school,u.credit_score AS score,u.preset_tags_json AS tags,
            """ + POSITIVE + """
            AS positive,
            (SELECT COUNT(*) FROM review v JOIN gathering t ON t.id=v.gathering_id WHERE t.credit_settled=1
             AND v.to_user_id=u.id AND v.rating>=4 AND v.tags_json REGEXP '准时|好相处|靠谱|氛围好|沟通顺畅|热心组织') AS praise,
            EXISTS (SELECT 1 FROM gathering_member m JOIN gathering g ON g.id=m.gathering_id
              WHERE m.user_id=u.id AND m.status=1 AND g.status IN (1,2,3,4) AND g.end_time>=DATE_SUB(#{now},INTERVAL 30 DAY)) AS active
            FROM `user` u WHERE u.id>#{after} AND u.id<>#{a.id} AND u.role=0 AND u.status=1 AND u.credit_score>=60
            AND NOT
            """ + FRIEND + SAFE + " ORDER BY u.id LIMIT 256")
    List<Person> people(Account a, LocalDateTime now, long after);

    record Card(long userId, long id, String title, String category, LocalDateTime startTime, LocalDateTime endTime,
                int status, int currentPeople, int maxPeople) {}
    @Select("""
            <script>SELECT u.id AS user_id,t.id,t.title,t.category,t.start_time,t.end_time,t.status,t.current_people,t.max_people
            FROM `user` u JOIN gathering t ON t.id=(SELECT g.id FROM gathering_member m JOIN gathering g ON g.id=m.gathering_id
            WHERE m.user_id=u.id AND m.status=1 AND <![CDATA[
            """ + VISIBLE + "]]> ORDER BY g.start_time,g.id LIMIT 1) WHERE u.id IN " + IDS + "</script>")
    List<Card> cards(Account a, Filter q, List<Long> ids);
}
