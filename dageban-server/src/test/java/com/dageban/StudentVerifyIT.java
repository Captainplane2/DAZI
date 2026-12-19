package com.dageban;

import com.dageban.seam.EmailSender;
import com.dageban.seam.ReportVerifier;
import com.dageban.seam.ReportVerifier.VerificationResult;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
        @Bean @Primary MockReportVerifier mockReportVerifier() { return new MockReportVerifier(); }
    }

    static class MockReportVerifier implements ReportVerifier {
        final Map<String, VerificationResult> reports = new ConcurrentHashMap<>();
        final Map<String, Integer> calls = new ConcurrentHashMap<>();

        @Override
        public VerificationResult verify(String code) {
            calls.merge(code, 1, Integer::sum);
            return reports.getOrDefault(code, new VerificationResult(false, null, null, null, true, null));
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired MockReportVerifier verifier;
    @Autowired JdbcTemplate jdbc;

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

    private static final LocalDate VALID_UNTIL = LocalDate.of(2026, 6, 30);
    private static final VerificationResult VALID = new VerificationResult(true, "HNU", 2, VALID_UNTIL, false, null);

    private JsonNode submit(String token, VerificationResult report) {
        String code = reportCode();
        verifier.reports.put(code, report);
        return request(POST, "/api/verify/chsi", token, Map.of("consent", true, "code", code), 0);
    }

    private void assertCipherCleared(String admin, String id) {
        request(GET, "/api/admin/verifies/" + id + "/official-url", admin, null, 40902);
        // 非待审状态本身就会拦截链接，单独只读核对密文是否确实清空。
        assertEquals(1, jdbc.queryForObject("SELECT code_cipher IS NULL FROM student_verify WHERE id=?", Integer.class, id));
    }

    private void assertApproved(JsonNode record) {
        assertEquals(1, record.required("status").asInt());
        assertEquals("HNU", record.required("schoolCode").asText());
        assertEquals(2, record.required("gender").asInt());
        assertEquals(VALID_UNTIL.toString(), record.required("validUntil").asText());
        assertEquals("", record.required("failReason").asText());
        assertEquals("", record.required("rejectReason").asText());
    }

    @Test
    void automaticApprovalPersistsReportAndUpgradesUser() {
        String token = account(email("hnu.edu.cn"), "HNU");
        var record = submit(token, VALID);
        assertApproved(record);
        assertEquals(2, request(GET, "/api/user/profile", token, null, 0).required("verifyLevel").asInt());
        assertCipherCleared(admin(), record.required("id").asText());
    }

    private void assertRejected(VerificationResult report, String reason) {
        String token = account(email("hnu.edu.cn"), "HNU");
        var record = submit(token, report);
        assertEquals(2, record.required("status").asInt());
        assertTrue(record.required("failReason").asText().contains(reason), record.toString());
        assertEquals(1, request(GET, "/api/user/profile", token, null, 0).required("verifyLevel").asInt());
        var notification = request(GET, "/api/notifications", token, null, 0).required("records").get(0);
        assertEquals(record.required("failReason"), notification.required("content"));
    }

    @Test
    void rejectsDifferentSchool() {
        assertRejected(new VerificationResult(true, "CSU", 2, VALID_UNTIL, false, null), "学校");
    }

    @Test
    void rejectsExpiredReport() {
        assertRejected(new VerificationResult(true, "HNU", 2, LocalDate.of(2025, 12, 31), false, null), "过期");
    }

    @Test
    void rejectsInactiveStudentWithVerifierReason() {
        assertRejected(new VerificationResult(false, "HNU", 2, VALID_UNTIL, false, "非在籍"), "非在籍");
    }

    @Test
    void resubmissionReplacesRejectionAndClearsOldReasons() {
        String token = account(email("hnu.edu.cn"), "HNU");
        var pending = request(POST, "/api/verify/chsi", token, Map.of("consent", true, "code", reportCode()), 0);
        var id = pending.required("id");
        request(POST, "/api/admin/verifies/" + id.asText() + "/reject", admin(), Map.of("rejectReason", "报告不符"), 0);
        var failed = submit(token, new VerificationResult(false, "HNU", 2, VALID_UNTIL, false, "非在籍"));
        assertEquals(id, failed.required("id"));
        assertEquals(2, failed.required("status").asInt());
        assertEquals("", failed.required("rejectReason").asText());
        assertEquals("非在籍", failed.required("failReason").asText());
        var approved = submit(token, VALID);
        assertEquals(id, approved.required("id"));
        assertApproved(approved);
    }

    @Test
    void retryOnlyReturnsOfficialUrlAndKeepsPendingForManualApproval() {
        String token = account(email("hnu.edu.cn"), "HNU");
        String code = reportCode();
        var pending = request(POST, "/api/verify/chsi", token, Map.of("consent", true, "code", code), 0);
        assertEquals(3, pending.required("status").asInt());
        String id = pending.required("id").asText();
        String path = "/api/admin/verifies/" + id;
        String admin = admin();
        var official = request(GET, path + "/official-url", admin, null, 0);
        assertEquals(1, official.size());
        assertFalse(official.required("url").asText().isBlank());
        var retry = request(POST, path + "/retry", admin, null, 0);
        assertEquals(1, verifier.calls.get(code), "只有首次提交可以调用核验服务");
        assertEquals(official, retry);
        var rows = request(GET, "/api/admin/verifies?page=1&size=100", admin, null, 0).required("records");
        JsonNode current = null;
        for (var row : rows) if (id.equals(row.required("id").asText())) current = row;
        assertNotNull(current);
        assertEquals(3, current.required("status").asInt());
        var approved = request(POST, path + "/approve", admin, Map.of("gender", 2), 0);
        assertEquals(4, approved.required("status").asInt());
        assertCipherCleared(admin, id);
        request(POST, path + "/retry", admin, null, 40902);
        assertEquals(1, verifier.calls.get(code));
    }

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
        var approved = request(POST, "/api/admin/verifies/" + id + "/approve", admin, Map.of("gender", 1), 0);
        assertEquals(4, approved.required("status").asInt());
        assertCipherCleared(admin, id);
        request(POST, "/api/admin/verifies/" + id + "/approve", admin, Map.of("gender", 2), 40902);
        var notifications = request(GET, "/api/notifications", token, null, 0).required("records");
        assertTrue(notifications.toString().contains("VERIFY_RESULT"));
        assertEquals(2, request(GET, "/api/user/profile", token, null, 0).required("verifyLevel").asInt());
        assertEquals("HNU", approved.required("schoolCode").asText());
        assertEquals(1, approved.required("gender").asInt());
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
        var rejected = request(POST, path, admin, Map.of("rejectReason", "报告信息不匹配"), 0);
        assertEquals(5, rejected.required("status").asInt());
        assertEquals("报告信息不匹配", rejected.required("rejectReason").asText());
        assertCipherCleared(admin, submitted.required("id").asText());
        var result = request(GET, "/api/notifications", token, null, 0).required("records");
        assertTrue(result.toString().contains("报告信息不匹配"));
    }
}
