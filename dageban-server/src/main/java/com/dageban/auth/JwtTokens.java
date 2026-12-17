package com.dageban.auth;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Date;

@Component
class JwtTokens {
    record Identity(long userId, int role) {}

    private final SecretKey key;
    private final Clock clock;

    JwtTokens(@Value("${JWT_SECRET}") String secret, Clock clock) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.clock = clock;
    }

    String issue(UserMapper.Account account) {
        var now = clock.instant();
        return Jwts.builder().claim("userId", account.id()).claim("role", account.role())
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(Duration.ofDays(1))))
                .signWith(key).compact();
    }

    Identity authenticate(String header) {
        if (header == null || !header.startsWith("Bearer ")) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        try {
            var claims = Jwts.parser().verifyWith(key).clock(() -> Date.from(clock.instant())).build()
                    .parseSignedClaims(header.substring(7)).getPayload();
            Long userId = claims.get("userId", Long.class);
            Integer role = claims.get("role", Integer.class);
            if (userId != null && role != null && claims.getExpiration() != null
                    && clock.instant().isBefore(claims.getExpiration().toInstant())) {
                return new Identity(userId, role);
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            // 签名、格式和过期错误均返回相同的登录提示。
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
}
