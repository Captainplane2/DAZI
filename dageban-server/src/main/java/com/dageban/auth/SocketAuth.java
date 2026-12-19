package com.dageban.auth;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.springframework.stereotype.Component;

@Component
public class SocketAuth {
    public record Banned(long userId) {}

    private final JwtTokens tokens;
    private final AccountStatus status;

    SocketAuth(JwtTokens tokens, AccountStatus status) {
        this.tokens = tokens;
        this.status = status;
    }

    public long authenticate(String token) {
        var identity = tokens.authenticate(token == null ? null : "Bearer " + token);
        if (identity.role() != 0) throw new BusinessException(ErrorCode.FORBIDDEN);
        return status.requireActive(identity).id();
    }

    public void requireActive(long id) {
        status.requireActive(new JwtTokens.Identity(id, 0));
    }
}
