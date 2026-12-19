package com.dageban.auth;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class AuthConfiguration implements WebMvcConfigurer {
    private final JwtTokens tokens;
    private final AccountStatus status;

    AuthConfiguration(JwtTokens tokens, AccountStatus status) {
        this.tokens = tokens;
        this.status = status;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof org.springframework.web.method.HandlerMethod method
                        && method.getBeanType().getName().equals("com.dageban.gathering.GatheringController")
                        && (method.getMethod().getName().equals("preview") || method.getMethod().getName().equals("previewDetail"))
                        && "GET".equals(request.getMethod()) && "true".equals(request.getParameter("preview"))) return true;
                var identity = tokens.authenticate(request.getHeader(HttpHeaders.AUTHORIZATION));
                request.setAttribute("account", status.requireActive(identity));
                return true;
            }
        }).addPathPatterns("/api/**").excludePathPatterns("/api/health", "/api/auth/email-code",
                "/api/auth/register", "/api/auth/login");

        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                var account = (UserMapper.Account) request.getAttribute("account");
                if (account.role() != 1) throw new BusinessException(ErrorCode.FORBIDDEN);
                return true;
            }
        }).addPathPatterns("/api/admin/**");
    }
}
