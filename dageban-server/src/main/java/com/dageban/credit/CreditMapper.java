package com.dageban.credit;

import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
interface CreditMapper {
    @Select("""
            SELECT id, change_val, balance_after, reason_type, ref_gathering_id, remark, created_at
            FROM credit_log WHERE user_id = #{userId} ORDER BY created_at DESC, id DESC LIMIT #{offset}, #{size}
            """)
    List<CreditService.Log> logs(long userId, long offset, int size);

    @Select("SELECT COUNT(*) FROM credit_log WHERE user_id = #{userId}")
    long count(long userId);

    @Select("SELECT credit_score FROM `user` WHERE id = #{userId} FOR UPDATE")
    int lockScore(long userId);

    @Update("UPDATE `user` SET credit_score = #{balance}, frozen_until = COALESCE(#{freeze}, frozen_until) WHERE id = #{userId}")
    void update(long userId, int balance, LocalDateTime freeze);

    @Insert("""
            INSERT INTO credit_log (user_id, change_val, balance_after, reason_type, ref_gathering_id, created_at)
            VALUES (#{userId}, #{change}, #{balance}, #{reason}, #{gatheringId}, #{now})
            """)
    void insertLog(long userId, int change, int balance, CreditService.Reason reason, Long gatheringId, LocalDateTime now);
}
