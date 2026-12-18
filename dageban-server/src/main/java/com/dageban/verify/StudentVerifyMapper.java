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

    @Insert("INSERT INTO student_verify(user_id,code_hash,code_cipher,status) VALUES(#{userId},#{codeHash},#{cipher},#{status})")
    int insert(long userId, String codeHash, String cipher, int status);

    @Update("UPDATE student_verify SET code_hash=#{codeHash},code_cipher=#{cipher},school_code=NULL,gender=NULL,valid_until=NULL,status=#{status},fail_reason=NULL,reject_reason=NULL,admin_id=NULL,reviewed_at=NULL WHERE user_id=#{userId}")
    int replace(long userId, String codeHash, String cipher, int status);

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

    @Update("UPDATE student_verify SET code_cipher=#{cipher},status=#{status},fail_reason=#{reason} WHERE id=#{id}")
    int retry(long id, String cipher, int status, String reason);

    @Update("UPDATE student_verify SET status=1,school_code=#{schoolCode},gender=#{gender},valid_until=#{validUntil},fail_reason=NULL,reject_reason=NULL,code_cipher=NULL,admin_id=#{adminId},reviewed_at=NOW() WHERE id=#{id} AND status=3")
    int approve(long id, String schoolCode, int gender, LocalDate validUntil, long adminId);

    @Update("UPDATE student_verify SET status=5,reject_reason=#{reason},code_cipher=NULL,admin_id=#{adminId},reviewed_at=NOW() WHERE id=#{id} AND status=3")
    int reject(long id, String reason, long adminId);

    @Update("UPDATE `user` SET verify_level=2,gender=#{gender} WHERE id=#{userId}")
    int upgrade(long userId, int gender);

    @Insert("INSERT INTO notification(user_id,type,title,content,ref_id) VALUES(#{userId},'VERIFY_RESULT',#{title},#{content},#{refId})")
    int notify(long userId, String title, String content, long refId);

    @Select("SELECT id,type,title,content,ref_id AS refId,is_read AS isRead,created_at AS createdAt FROM notification WHERE user_id=#{userId} ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}")
    List<Notification> notifications(long userId, int offset, int size);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id=#{userId}")
    long notificationCount(long userId);
}
