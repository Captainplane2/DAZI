package com.dageban.auth;

import com.dageban.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import static com.dageban.common.ErrorCode.*;

@Service
class AuthService implements ApplicationRunner {
    private static final Map<String, String> SCHOOLS = Map.of(
            "HNU", "hnu.edu.cn", "CSU", "csu.edu.cn", "HUNNU", "hunnu.edu.cn");
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final UserMapper users;
    private final EmailCodes codes;
    private final AccountStatus status;
    private final JwtTokens tokens;
    private final String adminEmail;
    private final String adminPassword;

    AuthService(UserMapper users, EmailCodes codes, AccountStatus status, JwtTokens tokens,
                @Value("${ADMIN_EMAIL:}") String adminEmail, @Value("${ADMIN_PASSWORD:}") String adminPassword) {
        this.users = users;
        this.codes = codes;
        this.status = status;
        this.tokens = tokens;
        this.adminEmail = adminEmail.toLowerCase(Locale.ROOT);
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (adminEmail.isBlank() && adminPassword.isBlank()) return;
        if (!adminEmail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || adminEmail.length() > 100
                || adminPassword.isBlank() || !validPasswordLength(adminPassword)) {
            throw new IllegalStateException("管理员邮箱或初始密码配置不合法");
        }
        var existing = users.byEmail(adminEmail);
        if (existing == null) {
            users.insert(adminEmail, passwords.encode(adminPassword), "管理员", 1, "ADMIN");
        } else if (existing.role() != 1) {
            throw new IllegalStateException("管理员邮箱已被学生账号占用");
        }
    }

    private String availableEmail(String email, String school) {
        String normalized = email.toLowerCase(Locale.ROOT);
        String domain = normalized.substring(normalized.lastIndexOf('@') + 1);
        String base = SCHOOLS.get(school);
        if (base == null || !(domain.equals(base) || (domain.endsWith("." + base)
                && domain.indexOf('.') == domain.length() - base.length() - 1))) {
            throw new BusinessException(VALIDATION, "email 与所选学校 schoolCode 不匹配");
        }
        if (users.byEmail(normalized) != null) throw new BusinessException(DUPLICATE);
        return normalized;
    }

    void sendCode(String email, String school) {
        codes.send(availableEmail(email, school));
    }

    private boolean validPasswordLength(String password) {
        return password.length() >= 8 && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    UserMapper.Account register(String email, String school, String code, String password) {
        String normalized = availableEmail(email, school);
        if (!validPasswordLength(password)) {
            throw new BusinessException(VALIDATION, "password 至少 8 个字符且不超过 72 字节");
        }
        codes.consume(normalized, code);
        try {
            users.insert(normalized, passwords.encode(password), "新同学", 0, school);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(DUPLICATE);
        }
        return users.byEmail(normalized);
    }

    String login(String email, String password) {
        var account = users.byEmail(email.toLowerCase(Locale.ROOT));
        if (account == null || !validPasswordLength(password) || !passwords.matches(password, account.passwordHash())) {
            throw new BusinessException(UNAUTHORIZED, "邮箱或密码错误");
        }
        status.requireActive(account);
        return tokens.issue(account);
    }
}
