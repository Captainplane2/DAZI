package com.dageban;

import com.dageban.seam.EmailSender;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gathering.scan-delay-ms=20",
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"
})
class CreditIT {
    private static final String SCHEMA = "credit_it_" + UUID.randomUUID().toString().replace("-", "");
    private static final String URL = System.getenv().getOrDefault("IT_DB_URL", "jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai");
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();
    private static volatile Instant now = Instant.parse("2030-01-01T00:00:00Z");

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) throws Exception {
        try (var c = DriverManager.getConnection(URL, System.getenv().getOrDefault("IT_DB_USERNAME", "root"), System.getenv().getOrDefault("IT_DB_PASSWORD", "")); var s = c.createStatement()) {
            s.execute("CREATE DATABASE " + SCHEMA + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            for (String table : List.of("user", "student_verify", "gathering", "gathering_member", "chat_room", "sensitive_word", "notification", "credit_log", "report", "review", "gathering_block", "gathering_feedback")) s.execute("CREATE TABLE " + SCHEMA + ".`" + table + "` LIKE `" + table + "`");
        }
        registry.add("spring.datasource.url", () -> URL.replaceFirst("/[^/?]+(?=\\?|$)", "/" + SCHEMA));
        registry.add("JWT_SECRET", () -> UUID.randomUUID().toString());
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean @Primary Clock clockForTest() { return new Clock() { public Instant instant() { return now; } public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); } public Clock withZone(ZoneId zone) { return this; } }; }
        @Bean AutoCloseable cleanupSchema() { return () -> { try (var c = DriverManager.getConnection(URL, System.getenv().getOrDefault("IT_DB_USERNAME", "root"), System.getenv().getOrDefault("IT_DB_PASSWORD", "")); var s = c.createStatement()) { s.execute("DROP DATABASE " + SCHEMA); } }; }
        @Bean @Primary EmailSender mailbox() { return (recipient, subject, content) -> MAIL.put(recipient, content); }
    }

    @Autowired TestRestTemplate http;
    @Autowired Clock clock;

    private static final String LOGS = "/api/credit/logs";
    private static final String GATHERINGS = "/api/gatherings";

    private JsonNode req(HttpMethod method, String path, String token, Object body, int code) {
        var headers = new HttpHeaders(); headers.setContentType(MediaType.APPLICATION_JSON); if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), response.toString());
        assertEquals(code, response.getBody().required("code").asInt(), response.getBody().toString());
        return response.getBody().required("data");
    }

    private String student(String school) {
        String email = UUID.randomUUID() + "@" + school.toLowerCase() + ".edu.cn";
        req(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", school), 0);
        var m = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email)); assertTrue(m.find());
        req(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", school, "code", m.group(), "password", PASSWORD), 0);
        return login(email);
    }

    private String login(String email) {
        return req(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0).required("token").asText();
    }

    @Test
    void creditLogsReturnCurrentUserPagingContract() {
        String token = student("HNU");
        JsonNode page = req(GET, "/api/credit/logs?page=1&size=20", token, null, 0);
        assertEquals(1, page.required("page").asInt());
        assertEquals(20, page.required("size").asInt());
        assertTrue(page.required("records").isArray());
        assertEquals(0, page.required("total").asInt());
        req(GET, LOGS, null, null, 40101);
        req(GET, LOGS + "?page=0", token, null, 40001);
        req(GET, LOGS + "?size=101", token, null, 40001);
    }

    private Map<String, Object> draft(int minutesToStart) {
        var start = LocalDateTime.now(clock).plusMinutes(minutesToStart);
        return Map.of("category", "约饭", "title", "午餐", "locationName", "食堂", "maxPeople", 8,
                "startTime", start.toString(), "endTime", start.plusHours(1).toString(), "freeCancelMinutes", 30);
    }

    private String publish(String host, int minutesToStart) {
        return GATHERINGS + "/" + req(POST, GATHERINGS, host, draft(minutesToStart), 0).required("id").asLong();
    }

    private JsonNode profile(String token) {
        return req(GET, "/api/user/profile", token, null, 0);
    }

    private JsonNode logs(String token) {
        return req(GET, LOGS, token, null, 0).required("records");
    }

    @Test
    void lateQuitIsChargedOnceAndLogsArePrivateAndOrdered() {
        String host = student("HNU"), guest = student("CSU");
        String path = publish(host, 31);
        req(POST, path + "/join", guest, Map.of(), 0);
        req(POST, path + "/quit", guest, null, 0);
        assertEquals(80, profile(guest).required("creditScore").asInt());
        assertTrue(logs(guest).isEmpty());
        now = now.plusSeconds(61);
        for (int i = 0; i < 2; i++) {
            req(POST, path + "/join", guest, Map.of(), 0);
            req(POST, path + "/quit", guest, null, 0);
            req(POST, path + "/quit", guest, null, 40902);
        }
        assertEquals(70, profile(guest).required("creditScore").asInt());
        assertTrue(logs(host).isEmpty());
        var first = req(GET, LOGS + "?size=1", guest, null, 0);
        assertEquals(2, first.required("total").asInt());
        assertEquals(1, first.required("records").size());
        var log = first.required("records").get(0);
        assertEquals("LATE_QUIT", log.required("reasonType").asText());
        assertEquals(-5, log.required("changeVal").asInt());
        assertEquals(70, log.required("balanceAfter").asInt());
        assertEquals(path, GATHERINGS + "/" + log.required("refGatheringId").asLong());
        var second = req(GET, LOGS + "?page=2&size=1", guest, null, 0);
        assertEquals(75, second.required("records").get(0).required("balanceAfter").asInt());
        assertEquals(2, req(GET, "/api/notifications", guest, null, 0).required("records")
                .findValuesAsText("type").stream().filter("ATTENDANCE_PENALTY"::equals).count());
    }

    @Test
    void tc07OnlyLateHostCancellationChargesCurrentGuestsWithCap() {
        String host = student("HNU");
        var guests = List.of(student("HNU"), student("HNU"), student("HNU"), student("HNU"), student("HNU"), student("HNU"));
        String early = publish(host, 31);
        req(POST, early + "/join", guests.get(0), Map.of(), 0);
        req(POST, early + "/cancel", host, null, 0);
        req(POST, publish(host, 29) + "/cancel", host, null, 0);
        assertTrue(logs(host).isEmpty());
        assertEquals(80, profile(host).required("creditScore").asInt());
        for (int n : List.of(3, 6)) {
            String path = publish(host, 29);
            for (String guest : guests.subList(0, n)) req(POST, path + "/join", guest, Map.of(), 0);
            req(POST, path + "/cancel", host, null, 0);
            req(POST, path + "/cancel", host, null, 40902);
            var log = logs(host).required(0);
            assertEquals("INITIATOR_CANCEL", log.required("reasonType").asText());
            assertEquals(n == 3 ? -14 : -20, log.required("changeVal").asInt());
        }
        assertEquals(46, profile(host).required("creditScore").asInt());
        assertEquals(2, logs(host).size());
        req(POST, GATHERINGS, host, draft(60), 40304);
    }

    private void awaitStatus(String path, String host, int status) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertEquals(status, req(GET, path, host, null, 0).required("status").asInt()));
    }

    @Test
    void tc09FreezeRecoversAfterThreeThenSevenDaysAndPositiveChangesNeverRefreeze() {
        String host = student("HNU"), guest = student("CSU");
        String guestEmail = profile(guest).required("email").asText();
        String hostEmail = profile(host).required("email").asText();
        String path = publish(host, 20);
        for (int i = 1; i <= 7; i++) {
            req(POST, path + "/join", guest, Map.of(), 0);
            req(POST, path + "/quit", guest, null, 0);
            if (i % 3 == 0) {
                req(POST, path + "/join", guest, Map.of("force", true), 42901);
                req(POST, path + "/cancel", host, null, 0);
                now = now.plus(Duration.ofHours(1));
                path = publish(host, 20);
            }
        }
        assertEquals(45, profile(guest).required("creditScore").asInt());
        req(POST, path + "/join", guest, Map.of(), 0);
        now = now.plus(Duration.ofMinutes(20));
        awaitStatus(path, host, 3);
        var mark = Map.of("userId", profile(guest).required("id").asLong(), "attendanceStatus", 2);
        req(PUT, path + "/attendance", host, Map.of("items", List.of(mark)), 0);
        assertEquals(45, profile(guest).required("creditScore").asInt());
        now = now.plus(Duration.ofHours(25));
        String frozen = login(guestEmail);
        await().untilAsserted(() -> assertEquals(35, profile(frozen).required("creditScore").asInt()));
        assertEquals(1, profile(frozen).required("freezeCount").asInt());
        assertEquals("NO_SHOW", logs(frozen).required(0).required("reasonType").asText());

        now = now.plus(Duration.ofDays(3)).minusSeconds(1);
        String recovered = login(guestEmail), owner = login(hostEmail);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertEquals(82, profile(owner).required("creditScore").asInt()));
        assertEquals(35, profile(recovered).required("creditScore").asInt());
        String second = publish(owner, 60);
        var force = Map.of("force", true);
        req(POST, second + "/join", recovered, force, 40304);
        now = now.plusSeconds(1);
        req(POST, second + "/join", recovered, force, 0);
        String another = publish(student("HNU"), 180);
        req(POST, another + "/join", recovered, force, 40304);
        req(POST, GATHERINGS, recovered, draft(180), 40304);

        assertEquals(50, profile(recovered).required("creditScore").asInt());
        assertEquals("UNFREEZE_RECOVER", logs(recovered).at("/0/reasonType").asText());
        assertEquals(15, logs(recovered).at("/0/changeVal").asInt());
        now = now.plus(Duration.ofHours(26)).minusSeconds(2);
        String settled = login(guestEmail);
        awaitStatus(second, settled, 4);
        assertEquals(50, profile(settled).required("creditScore").asInt());
        now = now.plusSeconds(1);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertEquals(52, profile(settled).required("creditScore").asInt()));
        var entry = logs(settled).required(0);
        assertEquals("COMPLETE", entry.required("reasonType").asText());
        assertEquals(2, entry.required("changeVal").asInt());
        assertEquals(52, entry.required("balanceAfter").asInt());
        String third = publish(student("HNU"), 10);
        for (int i = 0; i < 3; i++) {
            req(POST, third + "/join", settled, force, 0);
            req(POST, third + "/quit", settled, null, 0);
        }
        assertEquals(2, profile(settled).required("freezeCount").asInt());
        now = now.plus(Duration.ofDays(7)).minusSeconds(1);
        String again = login(guestEmail);
        assertEquals(37, profile(again).required("creditScore").asInt());
        String fourth = publish(student("HNU"), 10);
        req(POST, fourth + "/join", again, force, 40304);
        now = now.plusSeconds(1);
        req(POST, fourth + "/join", again, force, 0);
        assertEquals(50, profile(again).required("creditScore").asInt());
        assertEquals(2, logs(again).findValuesAsText("reasonType").stream().filter("UNFREEZE_RECOVER"::equals).count());
        assertEquals(1, logs(again).findValuesAsText("reasonType").stream().filter("COMPLETE"::equals).count());
    }

    @Test
    void automaticCancellationWithTooFewGuestsDoesNotChargeAnyone() {
        String host = student("HNU"), guest = student("HNU");
        var draft = new HashMap<>(draft(10));
        draft.put("minPeople", 3);
        String path = GATHERINGS + "/" + req(POST, GATHERINGS, host, draft, 0).required("id").asLong();
        req(POST, path + "/join", guest, Map.of(), 0);
        now = now.plus(Duration.ofMinutes(10));
        awaitStatus(path, host, 5);
        assertTrue(logs(host).isEmpty());
        assertTrue(logs(guest).isEmpty());
    }
}
