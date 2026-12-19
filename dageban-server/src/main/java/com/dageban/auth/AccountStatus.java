package com.dageban.auth;

import com.dageban.common.BusinessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

import static com.dageban.common.ErrorCode.*;

@Service
public class AccountStatus {
    private final UserMapper users;
    private final StringRedisTemplate redis;

    private final org.springframework.context.ApplicationEventPublisher events;

    AccountStatus(UserMapper users, StringRedisTemplate redis, org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.users = users;
        this.redis = redis;
    }

    private String key(long id) { return "dazi:user:status:" + id; }

    UserMapper.Account requireActive(JwtTokens.Identity identity) {
        var account = users.byId(identity.userId());
        if (account == null || account.role() != identity.role()) throw new BusinessException(UNAUTHORIZED);
        requireActive(account);
        return account;
    }

    public void requireActive(UserMapper.Account account) {
        // 缓存淘汰时仍由数据库阻止已封禁账号，缓存单独标记也立即生效。
        if ("2".equals(redis.opsForValue().get(key(account.id()))) || account.status() == 2) {
            throw new BusinessException(BANNED);
        }
    }

    @Transactional
    public void change(long id, int status) {
        if (users.updateStatus(id, status) == 0) throw new BusinessException(NOT_FOUND);
        redis.opsForValue().set(key(id), Integer.toString(status), Duration.ofDays(1));
        if (status == 2) events.publishEvent(new SocketAuth.Banned(id));
    }
}
