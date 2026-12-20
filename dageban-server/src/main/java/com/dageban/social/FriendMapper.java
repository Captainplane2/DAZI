package com.dageban.social;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface FriendMapper {
    record Item(long id, long friendId, String nickname, String avatar, String schoolCode, int verifyLevel,
                long sourceGatheringId, int status, LocalDateTime createdAt) {}
    record Link(long id, long userId, long friendId, long sourceGatheringId, int status) {}
    record Student(long id, int role, int status, String schoolCode, int verifyLevel, int gender) {}
    record Gathering(long initiatorId, String initiatorSchool, int schoolScope, int genderLimit,
                     int status, LocalDateTime startTime, int currentPeople, int maxPeople) {}

    String FILTER = """
            FROM friendship f JOIN `user` u ON u.id = IF(#{status}=0,f.user_id,f.friend_id)
            WHERE f.status=#{status} AND ((#{status}=0 AND f.friend_id=#{uid}) OR (#{status}=1 AND f.user_id=#{uid}))
            """;
    @Select("""
            SELECT f.id,u.id AS friend_id,u.nickname,u.avatar,u.school_code,u.verify_level,
                   f.source_gathering_id,f.status,f.created_at
            """ + FILTER + " ORDER BY f.created_at DESC,f.id DESC LIMIT #{size} OFFSET #{offset}")
    List<Item> list(long uid, int status, int size, long offset);
    @Select("SELECT COUNT(*) " + FILTER)
    long count(long uid, int status);

    @Select("""
            SELECT initiator_id,initiator_school,school_scope,gender_limit,status,start_time,current_people,max_people
            FROM gathering WHERE id=#{id} FOR UPDATE
            """)
    Gathering lockGathering(long id);
    @Select("SELECT id,role,status,school_code,verify_level,gender FROM `user` WHERE id=#{id} FOR UPDATE")
    Student lockStudent(long id);
    @Select("SELECT attendance_status FROM gathering_member WHERE gathering_id=#{g} AND user_id=#{uid} AND status=1 FOR UPDATE")
    Integer attendance(long g, long uid);

    String LINK = "SELECT id,user_id,friend_id,source_gathering_id,status FROM friendship ";
    @Select(LINK + "WHERE id=#{id}")
    Link locate(long id);
    @Select(LINK + "WHERE user_id=#{uid} AND friend_id=#{other} FOR UPDATE")
    Link lock(long uid, long other);
    @Insert("""
            INSERT INTO friendship(user_id,friend_id,source_gathering_id,status,created_at)
            VALUES(#{uid},#{other},#{g},#{status},#{now})
            """)
    int insert(long uid, long other, long g, int status, LocalDateTime now);
    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();
    @Update("UPDATE friendship SET status=#{status} WHERE id=#{id} AND status=0")
    int decide(long id, int status);
    @Delete("DELETE FROM friendship WHERE id=#{id} AND status=2")
    int clearRejected(long id);
    @Delete("DELETE FROM friendship WHERE id IN (#{left},#{right}) AND status=1")
    int remove(long left, long right);
}
