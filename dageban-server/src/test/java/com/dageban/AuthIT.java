package com.dageban;

import com.dageban.seam.EmailSender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${IT_DB_URL:jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai}",
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"
})
class AuthIT {
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String PROFILE = "/api/user/profile";
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();
    private static volatile Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        String secret = UUID.randomUUID().toString();
        registry.add("JWT_SECRET", () -> secret);
        registry.add("SITE_DOMAIN", () -> "campus.example");
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean
        RestTemplateBuilder httpClient() {
            // 旧版 HttpURLConnection 在流式 POST 收到 401 时无法读取业务响应。
            return new RestTemplateBuilder().requestFactory(JdkClientHttpRequestFactory.class);
        }

        @Bean @Primary
        Clock testClock() {
            return new Clock() {
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
                public Instant instant() { return now; }
            };
        }

        @Bean @Primary
        EmailSender mailbox() {
            return (recipient, subject, content) -> MAIL.put(recipient, content);
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired ObjectMapper mapper;

    private JsonNode request(HttpMethod method, String path, String token, Object body, int code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path);
        var json = response.getBody();
        assertNotNull(json);
        assertEquals(code, json.required("code").asInt(), path);
        assertTrue(json.hasNonNull("message"));
        return json.required("data");
    }

    @Test
    void mobilePreflightUsesExactOriginsAndDoesNotGrantAccess() {
        for (String origin : List.of("https://localhost", "capacitor://localhost", "https://campus.example", "https://localhost.example")) {
            for (String path : List.of(PROFILE, "/api/admin/users/1/status")) {
                var response = http.exchange(path, OPTIONS, new HttpEntity<>(Map.of(), preflight(origin)), String.class);
                if (origin.equals("https://localhost.example")) {
                    assertTrue(response.getStatusCode().is4xxClientError());
                    assertNull(response.getHeaders().getAccessControlAllowOrigin());
                } else {
                    assertTrue(response.getStatusCode().is2xxSuccessful());
                    assertEquals(origin, response.getHeaders().getAccessControlAllowOrigin());
                    assertTrue(response.getHeaders().getAccessControlAllowMethods().contains(PUT));
                    assertTrue(response.getHeaders().getAccessControlAllowHeaders().stream().anyMatch(h -> h.equalsIgnoreCase("authorization")));
                }
            }
        }
        var headers = new HttpHeaders();
        headers.setOrigin("https://localhost");
        var response = http.exchange(PROFILE, GET, new HttpEntity<>(headers), JsonNode.class);
        assertEquals(401, response.getStatusCode().value());
        assertEquals("https://localhost", response.getHeaders().getAccessControlAllowOrigin());
    }

    private HttpHeaders preflight(String origin) {
        var headers = new HttpHeaders();
        headers.setOrigin(origin);
        headers.setAccessControlRequestMethod(PUT);
        headers.setAccessControlRequestHeaders(List.of("authorization", "content-type"));
        return headers;
    }

    private String email(String domain) { return UUID.randomUUID() + "@" + domain; }

    private String send(String email, String school, int expected) {
        var data = request(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", school), expected);
        if (expected != 0) return null;
        assertTrue(data.isNull());
        var match = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(match.find());
        return match.group();
    }

    private JsonNode register(String email, String school, String code, int expected) {
        return request(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", school,
                "code", code, "password", PASSWORD, "role", 1), expected);
    }

    private String login(String email) {
        return request(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0)
                .required("token").asText();
    }

    private String student() {
        String email = email("hnu.edu.cn");
        register(email, "HNU", send(email, "HNU", 0), 0);
        return login(email);
    }

    @ParameterizedTest
    @CsvSource({"HNU,hnu.edu.cn", "HNU,mail.hnu.edu.cn", "CSU,csu.edu.cn", "CSU,stu.csu.edu.cn",
            "HUNNU,hunnu.edu.cn", "HUNNU,mail.hunnu.edu.cn"})
    void schoolRegistration(String school, String domain) {
        String email = email(domain);
        String code = send(email, school, 0);
        register(email, "ADMIN", code, 40001);
        var user = register(email, school, code, 0);
        assertEquals(school, user.required("schoolCode").asText());
        assertEquals(0, user.required("role").asInt());
        assertEquals(1, user.required("verifyLevel").asInt());
        assertEquals(80, user.required("creditScore").asInt());
        assertFalse(user.has("passwordHash"));
        register(email, school, code, 40904);
        send(email, school, 40904);
        request(POST, "/api/auth/login", null, Map.of("email", email, "password", "wrong-password"), 40101);
        assertEquals(email, request(GET, PROFILE, login(email), null, 0).required("email").asText());
    }

    @Test
    void rejectsUnrelatedSchoolsAndMalformedInputs() {
        for (String domain : new String[]{"hnu.edu.cn.invalid", "nothnu.edu.cn", "a.b.hnu.edu.cn", "csu.edu.cn"}) {
            send(email(domain), "HNU", 40001);
        }
        request(POST, "/api/auth/register", null, Map.of(), 40001);
        request(POST, "/api/auth/login", null, "{", 40001);
    }

    @Test
    void cooldownAndExpiryBoundaries() {
        String email = email("hnu.edu.cn");
        send(email, "HNU", 0);
        now = now.plusSeconds(59);
        send(email.toUpperCase(java.util.Locale.ROOT), "HNU", 42901);
        now = now.plusSeconds(1);
        String code = send(email, "HNU", 0);
        now = now.plusSeconds(300);
        register(email, "HNU", code, 40001);
        String fresh = send(email, "HNU", 0);
        now = now.plusSeconds(299);
        register(email, "HNU", fresh, 0);
    }

    @Test
    void fiveMistakesLockRegistrationAndResendingEvenAfterCodeRotation() {
        String email = email("hnu.edu.cn");
        String code = send(email, "HNU", 0);
        for (int i = 0; i < 4; i++) register(email, "HNU", wrong(code), 40001);
        now = now.plusSeconds(60);
        String next = send(email, "HNU", 0);
        register(email, "HNU", wrong(next), 42901);
        register(email, "HNU", next, 42901);
        now = now.plusSeconds(1799);
        send(email, "HNU", 42901);
        now = now.plusSeconds(1);
        register(email, "HNU", send(email, "HNU", 0), 0);
    }

    private String wrong(String code) { return code.equals("000000") ? "111111" : "000000"; }

    @Test
    void jwtHasRoleUserAndExactLifetime() throws Exception {
        request(GET, PROFILE, null, null, 40101);
        request(GET, PROFILE, "invalid", null, 40101);
        String token = student();
        JsonNode claims = mapper.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertEquals(0, claims.required("role").asInt());
        assertEquals(86400, claims.required("exp").asLong() - claims.required("iat").asLong());
        now = now.plusSeconds(86399);
        assertEquals(claims.required("userId").asLong(), request(GET, PROFILE, token, null, 0).required("id").asLong());
        now = now.plusSeconds(1);
        request(GET, PROFILE, token, null, 40101);
    }

    @Test
    void profileUpdatesAndPublicCardProtectPrivateFields() {
        String token = student();
        request(PUT, PROFILE, token, Map.of("nickname", "  "), 40001);
        var catalog = request(GET, "/api/tags", token, null, 0);
        assertEquals(7, catalog.required("maxPreset").asInt());
        assertTrue(catalog.required("interests").toString().contains("羽毛球"));
        request(PUT, PROFILE, token, Map.of("nickname", "甲", "presetTags", List.of("库外标签")), 40001);
        request(PUT, PROFILE, token, Map.of("nickname", "甲", "customTags", List.of("甲", "乙", "丙")), 40001);
        request(PUT, PROFILE, token, Map.of("nickname", "甲", "customTags", List.of("甲".repeat(13))), 40001);
        request(PUT, PROFILE, token, Map.of("nickname", "甲", "presetTags", List.of("羽毛球"),
                "customTags", List.of(" 早八 ", "早八")), 0);
        var patch = new java.util.HashMap<String,Object>();
        patch.put("nickname", "甲");
        patch.put("customTags", null);
        request(PUT, PROFILE, token, patch, 0);
        String avatar = "https://example.org/a.png";
        request(PUT, PROFILE, token, Map.of("nickname", "同学甲", "avatar", avatar, "role", 1), 0);
        var me = request(GET, PROFILE, token, null, 0);
        assertEquals(0, me.required("role").asInt());
        assertEquals(avatar, me.required("avatar").asText());
        var card = request(GET, "/api/users/" + me.required("id").asLong(), student(), null, 0);
        assertEquals("同学甲", card.required("nickname").asText());
        assertEquals(avatar, card.required("avatar").asText());
        assertFalse(me.required("reputationDormant").asBoolean());
        assertEquals(0, me.required("freezeCount").asInt());
        for (var view : List.of(me, card)) {
            assertEquals("GOOD", view.required("creditLevel").asText());
            assertEquals("羽毛球", view.at("/presetTags/0").asText());
            assertEquals(1, view.required("customTags").size());
            assertEquals("早八", view.at("/customTags/0").asText());
        }
        assertTrue(card.required("recentGatherings").isEmpty());
        for (String field : new String[]{"email", "password", "passwordHash", "role", "status", "frozenUntil", "creditScore", "freezeCount"}) {
            assertFalse(card.has(field));
        }
        request(GET, "/api/users/9223372036854775807", token, null, 40401);
    }

    @Test
    void adminIsolationAndImmediateBan() {
        String token = student();
        var me = request(GET, PROFILE, token, null, 0);
        String path = "/api/admin/users/" + me.required("id").asLong() + "/status";
        request(GET, "/api/admin/users", null, null, 40101);
        request(GET, "/api/admin/users", token, null, 40303);
        request(PUT, path, token, Map.of("status", 2), 40303);
        String admin = login(ADMIN);
        request(PUT, path, admin, Map.of("status", 2), 0);
        request(GET, PROFILE, token, null, 40301);
        request(GET, "/api/admin/users", token, null, 40301);
        request(POST, "/api/auth/login", null, Map.of("email", me.get("email").asText(), "password", PASSWORD), 40301);
        request(PUT, path, admin, Map.of("status", 1), 0);
        request(GET, PROFILE, login(me.get("email").asText()), null, 0);
    }
}
