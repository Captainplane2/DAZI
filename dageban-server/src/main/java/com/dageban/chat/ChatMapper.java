package com.dageban.chat;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface ChatMapper {
    record Access(long roomId, int roleTag, String nickname, String avatar, String restriction) {
        boolean locked() { return roleTag == 3 && restriction != null; }
        void requireReadable() {
            if (locked()) throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    record Message(long id, long roomId, long senderId, String senderNickname, String senderAvatar,
                   int roleTag, int msgType, String content, Object extra, String clientMsgId, LocalDateTime createdAt) {}

    @Select("""
            SELECT r.id AS roomId, COALESCE(m.role, 3) AS roleTag, u.nickname, u.avatar,
                CASE WHEN r.status = 3 OR g.status = 5 OR DATE_ADD(g.end_time, INTERVAL 24 HOUR) <= #{now} THEN 'READONLY'
                     WHEN g.status IN (3,4) OR g.start_time <= #{now} THEN 'ONGOING'
                     WHEN r.status = 2 OR g.status = 2 THEN 'FULL' END AS restriction
            FROM gathering g JOIN chat_room r ON r.gathering_id = g.id
            JOIN `user` u ON u.id = #{userId} AND u.role = 0 AND u.status = 1
            LEFT JOIN gathering_member m ON m.gathering_id = g.id AND m.user_id = u.id AND m.status = 1
            WHERE g.id = #{id} AND (g.school_scope = 2 OR g.initiator_school = u.school_code)
            """)
    Access access(long id, long userId, LocalDateTime now);

    @Select("SELECT id FROM gathering WHERE id = #{id} FOR UPDATE")
    Long lockGathering(long id);
    @Insert("""
            INSERT INTO chat_message(room_id,sender_id,role_tag,msg_type,content,extra_json,created_at)
            VALUES(#{roomId},#{userId},#{role},#{type},#{content},CAST(#{extra} AS JSON),#{now})
            """)
    void insert(@org.apache.ibatis.annotations.Param("roomId") long roomId,
                @org.apache.ibatis.annotations.Param("userId") long userId,
                @org.apache.ibatis.annotations.Param("role") int role,
                @org.apache.ibatis.annotations.Param("type") int type,
                @org.apache.ibatis.annotations.Param("content") String content,
                @org.apache.ibatis.annotations.Param("extra") String extra,
                @org.apache.ibatis.annotations.Param("now") LocalDateTime now);

    @Select("SELECT LAST_INSERT_ID()") long insertedId();
    @Select("""
            SELECT c.id,c.room_id AS roomId,c.sender_id AS senderId,u.nickname AS senderNickname,
                   u.avatar AS senderAvatar,c.role_tag AS roleTag,c.msg_type AS msgType,c.content,
                   c.extra_json AS extra,NULL AS clientMsgId,c.created_at AS createdAt
            FROM chat_message c JOIN `user` u ON u.id = c.sender_id
            WHERE c.room_id = #{roomId} AND c.id < #{beforeId}
            ORDER BY c.id DESC LIMIT #{limit}
            """)
    List<Message> history(long roomId, long beforeId, int limit);
}
