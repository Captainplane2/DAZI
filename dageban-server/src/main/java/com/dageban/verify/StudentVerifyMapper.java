package com.dageban.verify;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface StudentVerifyMapper {
    record Verification(long id, long userId, String schoolCode, Integer gender, LocalDate validUntil,
                        int status, String failReason, String rejectReason, long createdAt) { }
    record Notification(long id, String type, String title, String content, Long refId, int isRead,
                        LocalDateTime createdAt) { }

    @Select("SELECT id FROM student_verify WHERE user_id=#{userId}")
    Long idByUser(long userId);

    @Select("SELECT user_id FROM student_verify WHERE code_hash=#{codeHash}")
    Long userByHash(String codeHash);

    record Decision(int status, String schoolCode, Integer gender, LocalDate validUntil, String failReason) { }

    @Insert("""
            INSERT INTO student_verify(user_id,code_hash,code_cipher,status,school_code,gender,valid_until,fail_reason)
            VALUES(#{userId},#{codeHash},#{cipher},#{decision.status},#{decision.schoolCode},
                   #{decision.gender},#{decision.validUntil},#{decision.failReason})
            """)
    int insert(long userId, String codeHash, String cipher, Decision decision);

    @Update("""
            UPDATE student_verify SET code_hash=#{codeHash},code_cipher=#{cipher},status=#{decision.status},
                school_code=#{decision.schoolCode},gender=#{decision.gender},valid_until=#{decision.validUntil},
                fail_reason=#{decision.failReason},reject_reason=NULL,admin_id=NULL,reviewed_at=NULL
            WHERE user_id=#{userId}
            """)
    int replace(long userId, String codeHash, String cipher, Decision decision);

    @Select("SELECT id,user_id AS userId,school_code AS schoolCode,gender,valid_until AS validUntil,status,fail_reason AS failReason,reject_reason AS rejectReason,UNIX_TIMESTAMP(updated_at) AS createdAt FROM student_verify WHERE user_id=#{userId}")
    Verification byUser(long userId);

    @Select("SELECT id,user_id AS userId,school_code AS schoolCode,gender,valid_until AS validUntil,status,fail_reason AS failReason,reject_reason AS rejectReason,UNIX_TIMESTAMP(updated_at) AS createdAt FROM student_verify WHERE id=#{id}")
    Verification byId(long id);

    @Select("SELECT v.id,v.user_id AS userId,v.school_code AS schoolCode,v.gender,v.valid_until AS validUntil,v.status,v.fail_reason AS failReason,v.reject_reason AS rejectReason,UNIX_TIMESTAMP(v.updated_at) AS createdAt FROM student_verify v ORDER BY v.updated_at DESC LIMIT #{size} OFFSET #{offset}")
    List<Verification> page(int offset, int size);

    @Select("SELECT COUNT(*) FROM student_verify")
    long count();

    @Select("SELECT code_cipher FROM student_verify WHERE id=#{id}")
    String cipher(long id);

    @Update("UPDATE student_verify SET status=4,school_code=#{schoolCode},gender=#{gender},valid_until=NULL,fail_reason=NULL,reject_reason=NULL,code_cipher=NULL,admin_id=#{adminId},reviewed_at=NOW() WHERE id=#{id} AND status=3")
    int approve(long id, String schoolCode, int gender, long adminId);

    @Update("UPDATE student_verify SET status=5,reject_reason=#{reason},code_cipher=NULL,admin_id=#{adminId},reviewed_at=NOW() WHERE id=#{id} AND status=3")
    int reject(long id, String reason, long adminId);

    @Update("UPDATE `user` SET verify_level=2,gender=#{gender} WHERE id=#{userId}")
    int upgrade(long userId, int gender);

    @Insert("INSERT INTO notification(user_id,type,title,content,ref_id,created_at) VALUES(#{userId},#{type},#{title},#{content},#{refId},#{createdAt})")
    void insertNotice(long userId, String type, String title, String content, long refId, LocalDateTime createdAt);

    @Select("SELECT LAST_INSERT_ID()")
    long noticeId();

    @Update("""
            <script>UPDATE notification SET is_read = 1 WHERE user_id = #{userId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach></script>
            """)
    void markRead(long userId, List<Long> ids);

    @Select("SELECT id,type,title,content,ref_id AS refId,is_read AS isRead,created_at AS createdAt FROM notification WHERE user_id=#{userId} ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}")
    List<Notification> notifications(long userId, int offset, int size);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id=#{userId}")
    long notificationCount(long userId);
}
