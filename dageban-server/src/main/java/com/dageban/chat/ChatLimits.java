package com.dageban.chat;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

@Service
public class ChatLimits {
    private static final DefaultRedisScript<Long> GUEST = new DefaultRedisScript<>("""
            local now = tonumber(ARGV[1])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - 3600000)
            local last = redis.call('ZREVRANGE', KEYS[1], 0, 0, 'WITHSCORES')
            if (last[2] and now - tonumber(last[2]) < 5000) or redis.call('ZCARD', KEYS[1]) >= 30 then
                return 0
            end
            redis.call('ZADD', KEYS[1], now, ARGV[2])
            redis.call('PEXPIRE', KEYS[1], 3600000)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> QUIT = new DefaultRedisScript<>("""
            local now = tonumber(ARGV[1])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - 3600000)
            redis.call('ZADD', KEYS[1], now, ARGV[2])
            redis.call('PEXPIRE', KEYS[1], 3600000)
            if redis.call('ZCARD', KEYS[1]) >= 3 then
                redis.call('SET', KEYS[2], now + 3600000, 'PX', 3600000)
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;
    private final ChatMapper mapper;
    private final String prefix;

    ChatLimits(StringRedisTemplate redis, Clock clock, ChatMapper mapper, @Value("${spring.datasource.url}") String url) {
        this.redis = redis;
        this.clock = clock;
        this.mapper = mapper;
        this.prefix = "dageban:chat:" + UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)) + ":";
    }

    private String key(long userId, String scene) {
        return prefix + "{" + userId + "}:" + scene;
    }

    void reserveGuest(long userId) {
        String key = key(userId, "guest");
        String token = UUID.randomUUID().toString();
        if (!Long.valueOf(1).equals(redis.execute(GUEST, List.of(key), Long.toString(clock.millis()), token))) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) redis.opsForZSet().remove(key, token);
            }
        });
    }

    public void requireJoin(long gatheringId, long userId) {
        if (mapper.lockGathering(gatheringId) != null && mapper.blocked(gatheringId, userId) != null) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        String until = redis.opsForValue().get(key(userId, "cooldown"));
        if (until != null && Long.parseLong(until) > clock.millis()) throw new BusinessException(ErrorCode.RATE_LIMITED);
    }

    // 仅统计已提交的主动退局，移出成员及回滚不计入。
    public void recordQuit(long userId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                redis.execute(QUIT, List.of(key(userId, "quit"), key(userId, "cooldown")),
                        Long.toString(clock.millis()), UUID.randomUUID().toString());
            }
        });
    }
}
