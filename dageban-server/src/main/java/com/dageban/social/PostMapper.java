package com.dageban.social;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface PostMapper {
    record Row(long id, long authorId, String nickname, String avatar, String schoolCode, String content,
               String imagesJson, LocalDateTime createdAt, Long gatheringId, String title, String category,
               LocalDateTime startTime, LocalDateTime endTime, Integer status, Integer currentPeople,
               Integer maxPeople, Integer genderLimit, Long memberId) {}
    record Query(long viewer, String school, boolean admin, String authorSchool, Long gatheringId, Long id) {}
    record State(long authorId, int status) {}

    @Insert("""
            INSERT INTO post(author_id,gathering_id,content,images_json,created_at)
            VALUES(#{author},#{g},#{content},#{images},#{now})
            """)
    int insert(long author, Long g, String content, String images, LocalDateTime now);
    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    // 不可见的组局在关联时即被置空；筛选只匹配可见的 g.id，而非原始外键。
    String FROM = """
            FROM post p JOIN `user` u ON u.id=p.author_id
            LEFT JOIN gathering g ON g.id=p.gathering_id
              AND (#{q.admin} OR g.school_scope=2 OR g.initiator_school=#{q.school})
            LEFT JOIN gathering_member m ON m.gathering_id=g.id AND m.user_id=#{q.viewer} AND m.status=1
            WHERE p.status=1
            <if test='q.id != null'> AND p.id=#{q.id} </if>
            <if test='q.authorSchool != null'> AND u.school_code=#{q.authorSchool} </if>
            <if test='q.gatheringId != null'> AND g.id=#{q.gatheringId} </if>
            """;
    @Select("""
            <script>SELECT p.id,p.author_id,u.nickname,u.avatar,u.school_code,p.content,p.images_json,p.created_at,
                    g.id AS gathering_id,g.title,g.category,g.start_time,g.end_time,g.status,g.current_people,
                    g.max_people,g.gender_limit,m.id AS member_id
            """ + FROM + " ORDER BY p.created_at DESC,p.id DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<Row> list(@Param("q") Query query, @Param("size") int size, @Param("offset") long offset);
    @Select("<script>SELECT COUNT(*) " + FROM + "</script>")
    long count(@Param("q") Query query);

    @Select("SELECT author_id,status FROM post WHERE id=#{id} FOR UPDATE")
    State lock(long id);
    @Update("UPDATE post SET status=2 WHERE id=#{id} AND author_id=#{author} AND status=1")
    int remove(long id, long author);

    @Update("UPDATE post SET status=3 WHERE id=#{id} AND status=1")
    int takeDown(long id);
}
