package com.dageban;

import com.dageban.seam.EmailSender;
import com.dageban.seam.ReportVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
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
import java.util.Map;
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
class StudentVerifyIT {
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();
    private static volatile Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        registry.add("JWT_SECRET", () -> "0123456789abcdef0123456789abcdef");
        registry.add("VERIFY_AES_KEY", () -> java.util.Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("VERIFY_HASH_SALT", () -> "test-only-salt");
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean @Primary
        Clock testClock() {
            return new Clock() {
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
                public Instant instant() { return now; }
            };
        }
        @Bean @Primary EmailSender mailbox() { return (recipient, subject, content) -> MAIL.put(recipient, content); }
    }

    @Autowired TestRestTemplate http;

    private JsonNode request(HttpMethod method, String path, String token, Object body, int code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path + " " + response.getBody());
        JsonNode json = response.getBody();
        assertNotNull(json);
        assertEquals(code, json.required("code").asInt(), path + " " + json);
        return json.required("data");
    }

    private String email(String domain) { return UUID.randomUUID() + "@" + domain; }

    private String send(String email, String school) {
        request(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", school), 0);
        var matcher = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(matcher.find());
        return matcher.group();
    }

    private String account(String email, String school) {
        String code = send(email, school);
        request(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", school,
                "code", code, "password", PASSWORD), 0);
        return request(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0)
                .required("token").asText();
    }

    private String admin() {
        return request(POST, "/api/auth/login", null, Map.of("email", ADMIN, "password", PASSWORD), 0)
                .required("token").asText();
    }

    private String reportCode() { return UUID.randomUUID().toString().replace("-", "").substring(0, 12); }

    @Test
    void requiresConsentAndValidReportCode() {
        String token = account(email("hnu.edu.cn"), "HNU");
        request(POST, "/api/verify/chsi", token, Map.of("consent", false, "code", "123456789012"), 40001);
        request(POST, "/api/verify/chsi", token, Map.of("consent", true, "code", "123"), 40001);
    }

    @Test
    void manualQueueRejectsReplayAndApprovalClearsCipherAndNotifies() {
        String token = account(email("hnu.edu.cn"), "HNU");
        String other = account(email("csu.edu.cn"), "CSU");
        String code = reportCode();
        var submitted = request(POST, "/api/verify/chsi", token,
                Map.of("consent", true, "code", code), 0);
        assertEquals(3, submitted.required("status").asInt());
        request(POST, "/api/verify/chsi", other, Map.of("consent", true, "code", code), 40904);
        request(GET, "/api/admin/verifies", token, null, 40303);
        String admin = admin();
        var rows = request(GET, "/api/admin/verifies?page=1&size=20", admin, null, 0).required("records");
        JsonNode record = null;
        for (JsonNode row : rows) if (row.required("id").asLong() == submitted.required("id").asLong()) record = row;
        assertNotNull(record);
        for (String field : new String[]{"code", "codeCipher", "name", "idCard", "photo", "studentNo", "major", "educationLevel"}) {
            assertFalse(record.has(field), field);
        }
        String id = submitted.required("id").asText();
        var url = request(GET, "/api/admin/verifies/" + id + "/official-url", admin, null, 0);
        assertFalse(url.required("url").asText().isBlank());
        request(POST, "/api/admin/verifies/" + id + "/approve", admin, Map.of("gender", 1), 0);
        var notifications = request(GET, "/api/notifications", token, null, 0).required("records");
        assertTrue(notifications.toString().contains("VERIFY_RESULT"));
        assertEquals(2, request(GET, "/api/user/profile", token, null, 0).required("verifyLevel").asInt());
        assertEquals(1, request(GET, "/api/admin/verifies?page=1&size=20", admin, null, 0)
                .required("records").get(0).required("status").asInt());
    }

    @Test
    void rejectRequiresReasonAndKeepsItBounded() {
        String token = account(email("hunnu.edu.cn"), "HUNNU");
        var submitted = request(POST, "/api/verify/chsi", token,
                Map.of("consent", true, "code", reportCode()), 0);
        String admin = admin();
        String path = "/api/admin/verifies/" + submitted.required("id").asText() + "/reject";
        request(POST, path, admin, Map.of("rejectReason", " "), 40001);
        request(POST, path, admin, Map.of("rejectReason", "x".repeat(201)), 40001);
        request(POST, path, admin, Map.of("rejectReason", "报告信息不匹配"), 0);
        var result = request(GET, "/api/notifications", token, null, 0).required("records");
        assertTrue(result.toString().contains("报告信息不匹配"));
    }
}
