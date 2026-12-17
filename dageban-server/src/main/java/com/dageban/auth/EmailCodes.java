package com.dageban.auth;

import com.dageban.common.BusinessException;
import com.dageban.seam.EmailSender;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Locale;

import static com.dageban.common.ErrorCode.RATE_LIMITED;
import static com.dageban.common.ErrorCode.VALIDATION;

@Service
class EmailCodes {
    // 由同一脚本检查锁定、申请发送名额或消费验证码，重发不会清除累计错误。
    private static final DefaultRedisScript<Long> CODE = new DefaultRedisScript<>("""
            local code, failures, lock = KEYS[1], KEYS[2], KEYS[3]
            local op, now, value = ARGV[1], tonumber(ARGV[2]), ARGV[3]
            local sent = tonumber(redis.call('HGET', code, 'sent'))
            if op == 'cancel' then
                if sent == now and redis.call('HGET', code, 'value') == value then redis.call('DEL', code) end
                return 0
            end
            if tonumber(redis.call('GET', lock) or '0') > now then return 2 end
            if op == 'send' then
                if sent and now - sent < 60000 then return 2 end
                redis.call('HSET', code, 'sent', now, 'value', value)
                redis.call('EXPIRE', code, 300)
                return 0
            end
            if not sent or now - sent >= 300000 then return 1 end
            if redis.call('HGET', code, 'value') == value then
                redis.call('DEL', code, failures)
                return 0
            end
            if redis.call('INCR', failures) >= 5 then
                redis.call('SET', lock, now + 1800000, 'EX', 1800)
                redis.call('DEL', code, failures)
                return 2
            end
            redis.call('EXPIRE', failures, 1800)
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final EmailSender sender;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    EmailCodes(StringRedisTemplate redis, EmailSender sender, Clock clock) {
        this.redis = redis;
        this.sender = sender;
        this.clock = clock;
    }

    void send(String email) {
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        long now = clock.millis();
        execute(email, "send", now, code);
        try {
            sender.send(email, "搭个伴注册验证码", "您的验证码为 " + code + " ，5 分钟内有效，请勿转发。");
        } catch (RuntimeException ex) {
            execute(email, "cancel", now, code);
            throw ex;
        }
    }

    void consume(String email, String code) {
        execute(email, "verify", clock.millis(), code);
    }

    private void execute(String email, String operation, long time, String code) {
        String prefix = "dazi:auth:{" + email + "}:";
        long result = redis.execute(CODE, List.of(prefix + "code", prefix + "failures", prefix + "lock"),
                operation, Long.toString(time), code);
        if (result == 2) throw new BusinessException(RATE_LIMITED);
        if (result == 1) throw new BusinessException(VALIDATION, "code 验证码错误或已过期");
    }
}
