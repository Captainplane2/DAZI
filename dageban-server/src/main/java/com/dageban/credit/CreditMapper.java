package com.dageban.credit;

import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;

@Mapper
interface CreditMapper {
    @Select("SELECT credit_score FROM `user` WHERE id = #{userId} FOR UPDATE")
    int lockScore(long userId);

    @Update("UPDATE `user` SET credit_score = #{balance}, frozen_until = COALESCE(#{freeze}, frozen_until) WHERE id = #{userId}")
    void update(long userId, int balance, LocalDateTime freeze);

    @Insert("""
            INSERT INTO credit_log (user_id, change_val, balance_after, reason_type, ref_gathering_id, created_at)
            VALUES (#{userId}, #{change}, #{balance}, 'NO_SHOW', #{gatheringId}, #{now})
            """)
    void logNoShow(long userId, int change, int balance, long gatheringId, LocalDateTime now);
}
