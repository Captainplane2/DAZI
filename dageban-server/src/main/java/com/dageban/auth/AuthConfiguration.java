package com.dageban.auth;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class AuthConfiguration implements WebMvcConfigurer {
    private final JwtTokens tokens;
    private final AccountStatus status;
    private final String productionOrigin;

    AuthConfiguration(JwtTokens tokens, AccountStatus status,
                      @org.springframework.beans.factory.annotation.Value("${SITE_DOMAIN:${site.domain:}}") String siteDomain) {
        this.tokens = tokens;
        this.status = status;
        this.productionOrigin = siteDomain.isBlank() ? "" : "https://" + siteDomain;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        var origins = new java.util.ArrayList<String>(java.util.List.of("https://localhost", "capacitor://localhost"));
        if (!productionOrigin.isBlank()) origins.add(productionOrigin);
        registry.addMapping("/api/**").allowedOrigins(origins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false).maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (CorsUtils.isPreFlightRequest(request)) return true;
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
                if (CorsUtils.isPreFlightRequest(request)) return true;
                var account = (UserMapper.Account) request.getAttribute("account");
                if (account.role() != 1) throw new BusinessException(ErrorCode.FORBIDDEN);
                return true;
            }
        }).addPathPatterns("/api/admin/**");
    }
}
