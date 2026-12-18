package com.dageban.gathering;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface GatheringMapper {
    record Publisher(int verifyLevel, int gender, int creditScore, LocalDateTime frozenUntil) {}

    @Select("SELECT verify_level, gender, credit_score, frozen_until FROM `user` WHERE id = #{id} FOR UPDATE")
    Publisher lockPublisher(long id);

    @Select("SELECT COUNT(*) FROM gathering WHERE initiator_id = #{id} AND status IN (1, 2, 3)")
    int activeCount(long id);

    @Insert("""
            INSERT INTO gathering (initiator_id, initiator_school, category, title, description, start_time, end_time,
                free_cancel_minutes, attendance_window_minutes, min_people, max_people, current_people, gender_limit,
                school_scope, cost_type, budget_per_person, poi_id, location_name, address, lat, lng, status)
            VALUES (#{userId}, #{school}, #{r.category}, #{r.title}, #{r.description}, #{r.startTime}, #{r.endTime},
                #{r.freeCancelMinutes}, #{r.attendanceWindowMinutes}, #{r.minPeople}, #{r.maxPeople}, 1, #{r.genderLimit},
                #{r.schoolScope}, #{r.costType}, #{r.budgetPerPerson}, #{r.poiId}, #{r.locationName}, #{r.address},
                #{point.lat}, #{point.lng}, 1)
            """)
    void insert(long userId, String school, PublishRequest r, GatheringService.Point point);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Insert("INSERT INTO gathering_member (gathering_id, user_id, role, status) VALUES (#{id}, #{userId}, 1, 1)")
    void addHost(long id, long userId);

    @Insert("INSERT INTO chat_room (gathering_id, status) VALUES (#{id}, 1)")
    void openRoom(long id);

    @Select("""
            SELECT g.*, r.status AS room_status FROM gathering g JOIN chat_room r ON r.gathering_id = g.id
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

    @Select("""
            <script>
            SELECT m.gathering_id, m.user_id, m.role, u.nickname, u.avatar, u.school_code, u.verify_level, u.gender
            FROM gathering_member m JOIN `user` u ON u.id = m.user_id
            WHERE m.status = 1 AND m.gathering_id IN
            <foreach collection="list" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY m.role, m.id
            </script>
            """)
    List<GatheringView.Member> members(List<Long> ids);
}
