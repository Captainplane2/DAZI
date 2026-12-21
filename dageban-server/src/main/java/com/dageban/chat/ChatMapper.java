package com.dageban.chat;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface ChatMapper {
    record Access(long roomId, int roleTag, String nickname, String avatar, String restriction) {
        boolean locked() { return "BLOCKED".equals(restriction) || roleTag == 3 && restriction != null; }
        void requireReadable() {
            if (locked()) throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    record Message(long id, long roomId, long senderId, String senderNickname, String senderAvatar,
                   int roleTag, int msgType, String content, Object extra, String clientMsgId, LocalDateTime createdAt) {}
    record History(long id, long roomId, long senderId, String senderNickname, String senderAvatar,
                   int roleTag, int msgType, String content, Object extra, String clientMsgId, LocalDateTime createdAt,
                   boolean recalled, boolean recalledByInitiator) {}
    record Original(long senderId, LocalDateTime createdAt, boolean recalled) {}

    @Select("""
            SELECT r.id AS roomId, COALESCE(m.role, 3) AS roleTag, u.nickname, u.avatar,
                CASE WHEN b.id IS NOT NULL THEN 'BLOCKED'
                     WHEN r.status = 3 OR g.status = 5 OR DATE_ADD(g.end_time, INTERVAL 24 HOUR) <= #{now} THEN 'READONLY'
                     WHEN g.status IN (3,4) OR g.start_time <= #{now} THEN 'ONGOING'
                     WHEN r.status = 2 OR g.status = 2 THEN 'FULL' END AS restriction
            FROM gathering g JOIN chat_room r ON r.gathering_id = g.id
            JOIN `user` u ON u.id = #{userId} AND u.role = 0 AND u.status = 1
            LEFT JOIN gathering_member m ON m.gathering_id = g.id AND m.user_id = u.id AND m.status = 1
            LEFT JOIN gathering_block b ON b.gathering_id = g.id AND b.user_id = u.id
            WHERE g.id = #{id} AND (g.school_scope = 2 OR g.initiator_school = u.school_code)
            """)
    Access access(long id, long userId, LocalDateTime now);

    @Select("SELECT id FROM gathering WHERE id = #{id} FOR UPDATE")
    Long lockGathering(long id);
    @Insert("""
            INSERT INTO chat_message(room_id,sender_id,role_tag,msg_type,content,extra_json,created_at)
            VALUES(#{roomId},#{userId},#{role},#{type},#{content},CAST(#{extra} AS JSON),#{now})
            """)
    void insert(@Param("roomId") long roomId, @Param("userId") long userId, @Param("role") int role,
                @Param("type") int type, @Param("content") String content, @Param("extra") String extra,
                @Param("now") LocalDateTime now);

    @Select("SELECT LAST_INSERT_ID()") long insertedId();
    @Select("""
            SELECT c.id,c.room_id AS roomId,c.sender_id AS senderId,u.nickname AS senderNickname,
                   u.avatar AS senderAvatar,c.role_tag AS roleTag,c.msg_type AS msgType,
                   IF(c.is_recalled, NULL, c.content) AS content,
                   IF(c.is_recalled, NULL, CAST(c.extra_json AS CHAR CHARACTER SET utf8mb4)) AS extra,
                   NULL AS clientMsgId,c.created_at AS createdAt,c.is_recalled AS recalled,
                   COALESCE(c.recalled_by = g.initiator_id, 0) AS recalledByInitiator
            FROM chat_message c JOIN `user` u ON u.id = c.sender_id
            JOIN chat_room r ON r.id=c.room_id JOIN gathering g ON g.id=r.gathering_id
            WHERE c.room_id = #{roomId} AND c.id < #{beforeId}
            ORDER BY c.id DESC LIMIT #{limit}
            """)
    List<History> history(long roomId, long beforeId, int limit);

    @Select("SELECT sender_id AS senderId, created_at AS createdAt, is_recalled AS recalled FROM chat_message WHERE room_id=#{roomId} AND id=#{messageId}")
    Original original(long roomId, long messageId);

    @Update("""
            UPDATE chat_message SET is_recalled=1, recalled_by=#{userId}, recalled_at=#{now}
            WHERE room_id=#{roomId} AND id=#{messageId} AND is_recalled=0
            """)
    int recall(long roomId, long messageId, long userId, LocalDateTime now);

    @Select("SELECT COUNT(*) FROM chat_message WHERE room_id=#{roomId} AND sender_id=#{userId} AND role_tag=3")
    int guestCount(long roomId, long userId);

    @Select("SELECT COUNT(*) FROM `user` WHERE id=#{userId} AND credit_score>=60 AND (frozen_until IS NULL OR frozen_until<=#{now})")
    boolean canConsult(long userId, LocalDateTime now);

    @Select("SELECT id FROM gathering_block WHERE gathering_id=#{id} AND user_id=#{userId} FOR UPDATE")
    Long blocked(long id, long userId);

    @Insert("INSERT INTO gathering_block(gathering_id,user_id,created_by,created_at) VALUES(#{id},#{userId},#{host},#{now})")
    void block(long id, long userId, long host, LocalDateTime now);

    @Update("""
            UPDATE gathering_member SET status=2, canceled_at=#{now}, attendance_status=0, attendance_at=NULL
            WHERE gathering_id=#{id} AND user_id=#{userId} AND status=1 AND role=2
            """)
    int removeMember(long id, long userId, LocalDateTime now);

    @Update("""
            UPDATE gathering SET status=1, current_people=current_people-1
            WHERE id=#{id} AND status IN (1,2) AND start_time>#{now} AND current_people>1
            """)
    int releaseSeat(long id, LocalDateTime now);

    @Update("UPDATE chat_room SET status=1, readonly_at=NULL WHERE gathering_id=#{id} AND status=2")
    void reopen(long id);
}
