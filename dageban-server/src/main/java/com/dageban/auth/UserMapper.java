package com.dageban.auth;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper {
    public record Account(long id, String email, String passwordHash, String nickname, String avatar,
                   int role, String schoolCode, int verifyLevel, int gender, int creditScore, int status, int freezeCount) {}

    record Student(long id, String nickname, String avatar, String schoolCode, int verifyLevel, int creditScore,
                   int status, int freezeCount) {}

    record Details(String presets, String custom, int freezeCount) {}

    @Select("SELECT preset_tags_json,custom_tags_json,freeze_count FROM `user` WHERE id=#{id}")
    Details details(long id);

    String STUDENTS = """
            FROM `user` WHERE role=0
            <if test='schoolCode != null'> AND school_code=#{schoolCode} </if>
            <if test='status != null'> AND status=#{status} </if>
            """;

    @Select("<script>SELECT id,nickname,avatar,school_code,verify_level,credit_score,status,freeze_count " + STUDENTS
            + " ORDER BY id DESC LIMIT #{size} OFFSET #{offset}</script>")
    java.util.List<Student> students(String schoolCode, Integer status, int size, long offset);

    @Select("<script>SELECT COUNT(*) " + STUDENTS + "</script>")
    long studentCount(String schoolCode, Integer status);

    String SELECT = """
            SELECT id, email, password_hash, nickname, avatar, role, school_code, verify_level,
                   gender, credit_score, status, freeze_count FROM `user`
            """;

    @Select(SELECT + " WHERE email = #{email}")
    Account byEmail(String email);

    @Select(SELECT + " WHERE id = #{id}")
    Account byId(long id);

    @Insert("""
            INSERT INTO `user` (email, password_hash, nickname, role, school_code)
            VALUES (#{email}, #{hash}, #{nickname}, #{role}, #{school})
            """)
    void insert(String email, String hash, String nickname, int role, String school);

    @Update("""
            <script>UPDATE `user` SET nickname=#{nickname}, avatar=#{avatar}
            <if test='presets != null'>,preset_tags_json=#{presets}</if>
            <if test='custom != null'>,custom_tags_json=#{custom}</if>
            WHERE id=#{id}</script>
            """)
    void updateProfile(long id, String nickname, String avatar, String presets, String custom);

    @Update("UPDATE `user` SET verify_level = 2, gender = #{gender} WHERE id = #{id}")
    int updateVerification(long id, int gender);

    @Update("UPDATE `user` SET status = #{status} WHERE id = #{id} AND role = 0")
    int updateStatus(long id, int status);
}
