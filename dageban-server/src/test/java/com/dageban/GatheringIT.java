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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.awaitility.Awaitility.await;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gathering.scan-delay-ms=10",
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"
})
@DirtiesContext
@ExtendWith(OutputCaptureExtension.class)
class GatheringIT {
    private static final Instant BASE = Instant.parse("2030-01-01T00:00:00Z");
    private static volatile Instant now = BASE;
    @AfterEach void resetClock(CapturedOutput output) {
        now = BASE;
        assertFalse(output.getAll().contains("Unexpected error occurred in scheduled task"), "定时扫描异常，检查测试日志");
    }

    private static final String SCHEMA = "gathering_it_" + UUID.randomUUID().toString().replace("-", "");
    private static final String URL = System.getenv().getOrDefault("IT_DB_URL",
            "jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai");

    // 虚拟时间会推进全库组局，故仅复制空表，随测试上下文销毁临时库。
    private static void schema(boolean create) throws Exception {
        try (var connection = DriverManager.getConnection(URL, System.getenv().getOrDefault("IT_DB_USERNAME", "root"),
                System.getenv().getOrDefault("IT_DB_PASSWORD", "")); var sql = connection.createStatement()) {
            if (!create) {
                sql.execute("DROP DATABASE " + SCHEMA);
                return;
            }
            sql.execute("CREATE DATABASE " + SCHEMA + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            for (String table : List.of("user", "student_verify", "gathering", "gathering_member", "chat_room", "sensitive_word", "notification", "credit_log", "report", "review", "gathering_block", "gathering_feedback")) {
                sql.execute("CREATE TABLE " + SCHEMA + ".`" + table + "` LIKE `" + table + "`");
            }
        }
    }
    private static final String PATH = "/api/gatherings";
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) throws Exception {
        String isolated = URL.replaceFirst("/[^/?]+(?=\\?|$)", "/" + SCHEMA);
        if (isolated.equals(URL)) throw new IllegalStateException("无法隔离测试库");
        schema(true);
        registry.add("spring.datasource.url", () -> isolated);
        String secret = UUID.randomUUID().toString();
        registry.add("JWT_SECRET", () -> secret);
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean @Primary Clock clockForTest() {
            return new Clock() {
                public Instant instant() { return now; }
                public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
                public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
            };
        }
        @Bean AutoCloseable cleanupSchema() {
            return () -> schema(false);
        }
        @Bean @Primary EmailSender mailbox() { return (recipient, subject, content) -> MAIL.put(recipient, content); }
    }

    @Autowired TestRestTemplate http;

    private JsonNode request(HttpMethod method, String path, String token, Object body, int code) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        var json = response.getBody();
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path + " " + json);
        assertNotNull(json);
        assertEquals(code, json.required("code").asInt(), path + " " + json);
        if (code == 0) assertEquals("ok", json.required("message").asText());
        return json.required("data");
    }

    private String login(String email) {
        return request(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0)
                .required("token").asText();
    }

    private String student(String school) {
        String email = UUID.randomUUID() + "@" + school.toLowerCase() + ".edu.cn";
        request(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", school), 0);
        var matcher = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(matcher.find());
        request(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", school,
                "code", matcher.group(), "password", PASSWORD), 0);
        return login(email);
    }

    private Map<String, Object> draft(String category) {
        return new HashMap<>(Map.of("category", category, "title", "周末一起去", "locationName", "图书馆门口",
                "startTime", "2030-01-02T11:00:00", "endTime", "2030-01-02T14:00:00"));
    }

    @Test
    void guestPreviewExposesOnlyPublicCardsAndKeepsPrivateEndpointsProtected() {
        var publicDraft = draft("游客分类" + UUID.randomUUID().toString().substring(0, 8));
        publicDraft.put("schoolScope", 2);
        var published = request(POST, PATH, student("CSU"), publicDraft, 0);
        long id = published.required("id").asLong();
        String preview = PATH + "?preview=true&page=1&size=20&category=" + publicDraft.get("category");

        var page = request(GET, preview, null, null, 0);
        assertEquals(1, page.required("total").asInt());
        var card = page.required("records").get(0);
        var fields = new java.util.HashSet<String>();
        card.fieldNames().forEachRemaining(fields::add);
        assertEquals(java.util.Set.of("id", "title", "category", "startTime", "endTime", "status", "currentPeople", "maxPeople"), fields);
        assertEquals(id, card.required("id").asLong());
        String detail = PATH + "/" + id;
        assertEquals(card, request(GET, detail + "?preview=true", null, null, 0));
        for (String path : List.of(PATH, detail, detail + "?preview=false", PATH + "/mine?preview=true",
                detail + "/messages?preview=true", "/api/users/1?preview=true", "/api/notifications?preview=true")) {
            request(GET, path, null, null, 40101);
        }
        var anonymous = new TestRestTemplate();
        anonymous.getRestTemplate().setRequestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory());
        for (String path : List.of(PATH, detail + "/join", detail + "/quit", detail + "/cancel", "/api/files/upload")) {
            var upload = new org.springframework.util.LinkedMultiValueMap<String, Object>();
            upload.add("file", new org.springframework.core.io.ByteArrayResource(new byte[] {1}) {
                @Override public String getFilename() { return "test.png"; }
            });
            var result = anonymous.postForEntity(http.getRootUri() + path + "?preview=true",
                    path.equals("/api/files/upload") ? upload : null, JsonNode.class);
            assertEquals(HttpStatus.UNAUTHORIZED, result.getStatusCode(), path);
            assertEquals(40101, result.getBody().required("code").asInt(), path);
        }
        var student = student("HNU");
        assertTrue(request(GET, detail, student, null, 0).has("members"));
        assertEquals(card, request(GET, detail + "?preview=true", student, null, 0));
    }

    @Test
    void guestPreviewFiltersCountsAndRefreshesAtCapacityAndStartTime() {
        String category = UUID.randomUUID().toString().substring(0, 8);
        var body = draft(category);
        body.put("schoolScope", 1);
        long local = request(POST, PATH, student("CSU"), body, 0).required("id").asLong();
        request(GET, PATH + "/" + local + "?preview=true", null, null, 40401);
        request(GET, PATH + "/99999999?preview=true", null, null, 40401);
        body.put("schoolScope", 2);
        body.put("minPeople", 2);
        body.put("maxPeople", 2);
        String host = student("CSU");
        String member = student("HNU");
        long first = request(POST, PATH, host, body, 0).required("id").asLong();
        long second = request(POST, PATH, member, body, 0).required("id").asLong();
        String query = PATH + "?preview=true&category=" + category + "&schoolScope=1&size=1&page=";
        var page = request(GET, query + 2, null, null, 0);
        assertEquals(2, page.required("total").asInt());
        assertEquals(2, page.required("page").asInt());
        assertEquals(1, page.required("records").size());
        assertEquals(second, page.required("records").get(0).required("id").asLong());
        String detail = PATH + "/" + first;
        String preview = detail + "?preview=true";
        request(POST, detail + "/join", member, Map.of("force", true), 0);
        var full = request(GET, preview, null, null, 0);
        assertEquals(2, full.required("status").asInt());
        assertEquals(full.required("maxPeople"), full.required("currentPeople"));
        assertEquals(full, request(GET, query + 1, null, null, 0).required("records").get(0));
        request(POST, detail + "/quit", member, null, 0);
        assertEquals(1, request(GET, preview, null, null, 0).required("currentPeople").asInt());
        request(POST, detail + "/cancel", host, null, 0);
        request(GET, preview, null, null, 40401);
        assertEquals(1, request(GET, query + 1, null, null, 0).required("total").asInt());
        now = Instant.parse("2030-01-02T03:00:00Z");
        request(GET, PATH + "/" + second + "?preview=true", null, null, 40401);
        assertEquals(0, request(GET, query + 1, null, null, 0).required("total").asInt());
        now = Instant.parse("2030-01-02T06:00:00Z");
        request(GET, PATH + "/" + second + "?preview=true", null, null, 40401);
    }

    @Test
    void wordListFollowsPagingContract() {
        String admin = login(ADMIN);
        var page = request(GET, "/api/admin/sensitive-words?page=2&size=1", admin, null, 0);
        assertEquals(2, page.path("page").asInt());
        assertEquals(1, page.required("size").asInt());
        assertTrue(page.required("total").asLong() >= 0);
        assertTrue(page.required("records").size() <= 1);
    }

    @Test
    void adminWordChangesImmediatelyAffectTitleAndDescription() {
        String host = student("HNU");
        String admin = login(ADMIN);
        String path = "/api/admin/sensitive-words";
        String word = "测试词" + UUID.randomUUID().toString().substring(0, 8);
        var body = Map.of("word", word);
        request(POST, path, host, body, 40303);
        request(POST, path, admin, Map.of("word", "  "), 40001);
        var added = request(POST, path, admin, body, 0);
        String item = path + "/" + added.required("id").asLong();
        var payload = draft("约饭");
        try {
            request(POST, path, admin, body, 40904);
            request(DELETE, item, host, null, 40303);
            var words = request(GET, path, admin, null, 0).required("records");
            assertEquals(word, words.get(0).required("word").asText());
            payload.put("title", "包含" + word + "的标题");
            request(POST, PATH, host, payload, 40002);
            payload.put("title", "普通标题");
            payload.put("description", "说明包含" + word);
            request(POST, PATH, host, payload, 40002);
            assertEquals(0, request(GET, PATH + "/mine", host, null, 0).required("total").asInt());
        } finally {
            request(DELETE, item, admin, null, 0);
        }
        request(POST, PATH, host, payload, 0);
    }

    @Test
    void squareFiltersBeforePagingAndSortsFromCampusOrSuppliedPoint() {
        String viewer = student("CSU");
        String category = "运动" + UUID.randomUUID().toString().substring(0, 8);
        var nearby = request(POST, PATH, viewer, draft(category), 0);
        assertEquals(28.1558, nearby.required("lat").asDouble());
        assertEquals(112.9367, nearby.required("lng").asDouble());
        var other = draft(category);
        other.put("startTime", "2030-01-02T10:00:00");
        var early = request(POST, PATH, student("HNU"), other, 0);
        other.put("schoolScope", 1);
        request(POST, PATH, student("HUNNU"), other, 0);
        String url = PATH + "?category=" + category;
        var first = request(GET, url + "&size=1&page=1&sort=startTime", viewer, null, 0);
        assertEquals(2, first.required("total").asInt());
        assertEquals(1, first.required("records").size());
        assertEquals(early.get("id"), first.get("records").get(0).required("id"));
        var second = request(GET, url + "&size=1&page=2", viewer, null, 0);
        assertEquals(nearby.get("id"), second.get("records").get(0).required("id"));
        var local = request(GET, url + "&schoolScope=1", viewer, null, 0);
        assertEquals(1, local.required("total").asInt());
        assertEquals(nearby.get("id"), local.get("records").get(0).required("id"));
        var byDistance = request(GET, url + "&sort=distance&schoolScope=2", viewer, null, 0).required("records");
        assertEquals(nearby.get("id"), byDistance.get(0).required("id"));
        assertEquals(0, byDistance.get(0).required("distanceMeters").asInt());
        assertTrue(byDistance.get(1).required("distanceMeters").asInt() > 2500);
        assertEquals(1, byDistance.get(1).required("members").size());
        var positioned = request(GET, url + "&sort=distance&lat=28.1802&lng=112.9445", viewer, null, 0);
        assertEquals(early.get("id"), positioned.get("records").get(0).required("id"));
        request(GET, PATH + "?page=0", viewer, null, 40001);
        request(GET, PATH + "?lat=28.17", viewer, null, 40001);
        request(GET, PATH + "?sort=unknown", viewer, null, 40001);
    }

    @Test
    void campusOnlyDetailUsesSameVisibilityAsSquare() {
        var draft = draft("约饭");
        draft.put("schoolScope", 1);
        var created = request(POST, PATH, student("CSU"), draft, 0);
        String detail = PATH + "/" + created.required("id").asLong();
        request(GET, detail, student("CSU"), null, 0);
        request(GET, detail, student("HNU"), null, 40303);
    }

    @Test
    void mineOnlyReturnsCurrentUsersMemberships() {
        String host = student("HNU");
        var gathering = request(POST, PATH, host, draft("自习"), 0);
        var mine = request(GET, PATH + "/mine", host, null, 0);
        assertEquals(1, mine.required("page").asInt());
        assertEquals(20, mine.required("size").asInt());
        assertEquals(1, mine.required("total").asInt());
        assertEquals(gathering.get("id"), mine.required("records").get(0).required("id"));
        var empty = request(GET, PATH + "/mine", student("HNU"), null, 0);
        assertEquals(0, empty.required("records").size());
        assertEquals(0, empty.required("total").asInt());
    }

    @Test
    void rejectsInvalidFieldsBeforeWriting() {
        String host = student("CSU");
        for (var change : java.util.List.of(
                Map.of("lat", 28.13, "lng", 112.899999), Map.of("lat", 28.22, "lng", 112.980001),
                Map.of("lat", 28.129999, "lng", 112.90), Map.of("lat", 28.220001, "lng", 112.98),
                Map.of("lat", 28.18), Map.of("lng", 112.94), Map.of("minPeople", 1), Map.of("maxPeople", 9),
                Map.of("minPeople", 5, "maxPeople", 4), Map.of("attendanceWindowMinutes", 14),
                Map.of("attendanceWindowMinutes", 181), Map.of("genderLimit", 3), Map.of("schoolScope", 0),
                Map.of("costType", 5), Map.of("budgetPerPerson", -1), Map.of("freeCancelMinutes", -1),
                Map.of("title", " "), Map.of("description", "长".repeat(201)), Map.of("locationName", ""),
                Map.of("category", " "), Map.of("startTime", "2030-01-01T08:00:00"),
                Map.of("endTime", "2030-01-02T11:00:00"))) {
            var payload = draft("桌游");
            payload.putAll(change);
            request(POST, PATH, host, payload, 40001);
        }
        var valid = draft("桌游");
        valid.putAll(Map.of("lat", 28.13, "lng", 112.90, "minPeople", 8, "maxPeople", 8,
                "costType", 4, "schoolScope", 1, "attendanceWindowMinutes", 15));
        var result = request(POST, PATH, host, valid, 0);
        assertEquals(15, result.required("attendanceWindowMinutes").asInt());
        assertEquals(4, result.required("costType").asInt());
        assertEquals(7, result.required("remainingPeople").asInt());
    }

    @Test
    void defaultsAttendanceByActivityAndCoordinatesBySchool() {
        Map.of("运动", 30, "桌游", 30, "出游", 90, "其他", 90, "自习", 15, "约饭", 15).forEach((category, minutes) -> {
            var result = request(POST, PATH, student("HUNNU"), draft(category), 0);
            assertEquals(minutes, result.required("attendanceWindowMinutes").asInt(), category);
            assertEquals(28.1897, result.required("lat").asDouble());
            assertEquals(112.9442, result.required("lng").asDouble());
        });
        var custom = draft("运动");
        custom.putAll(Map.of("attendanceWindowMinutes", 180, "lat", 28.22, "lng", 112.98));
        assertEquals(180, request(POST, PATH, student("CSU"), custom, 0).required("attendanceWindowMinutes").asInt());
    }

    @Test
    void publishingRequiresMatchingVerificationAndRespectsActiveLimit() {
        String host = student("HNU");
        String admin = login(ADMIN);
        var payload = draft("约饭");
        payload.put("genderLimit", 2);
        request(POST, PATH, host, payload, 40302);
        request(POST, PATH, admin, draft("约饭"), 40303);
        request(POST, PATH, host, draft("约饭"), 0);
        request(POST, PATH, host, draft("约饭"), 40903);
        var verification = request(POST, "/api/verify/chsi", host, Map.of("consent", true,
                "code", UUID.randomUUID().toString().replace("-", "").substring(0, 12)), 0);
        request(POST, "/api/admin/verifies/" + verification.required("id").asText() + "/approve", admin, Map.of("gender", 1), 0);
        request(POST, PATH, host, payload, 40303);
        payload.put("genderLimit", 1);
        request(POST, PATH, host, payload, 0);
        request(POST, PATH, host, payload, 0);
        request(POST, PATH, host, payload, 40903);
    }

    @Test
    void joinConflictForceQuitAndHostCancelFollowContract() {
        String host = student("HNU");
        String guest = student("HNU");
        var created = request(POST, PATH, host, draft("约饭"), 0);
        String id = created.required("id").asText();
        request(POST, PATH + "/" + id + "/join", guest, Map.of(), 0);
        var conflict = draft("约饭");
        conflict.put("startTime", "2030-01-02T12:00:00");
        var other = request(POST, PATH, student("HNU"), conflict, 0);
        var conflictData = request(POST, PATH + "/" + other.required("id").asText() + "/join", guest, Map.of(), 40901);
        assertTrue(conflictData.required("conflicts").size() >= 1);
        request(POST, PATH + "/" + other.required("id").asText() + "/join", guest, Map.of("force", true), 0);
        request(POST, PATH + "/" + id + "/quit", host, Map.of(), 40903);
        request(POST, PATH + "/" + id + "/quit", guest, Map.of(), 0);
        var reopened = request(GET, PATH + "/" + id, host, null, 0);
        assertEquals(1, reopened.required("currentPeople").asInt());
        request(POST, PATH + "/" + id + "/cancel", host, Map.of(), 0);
        assertEquals(5, request(GET, PATH + "/" + id, host, null, 0).required("status").asInt());
    }

    private String publish(String host, int hour, int max) {
        var payload = draft("运动");
        payload.put("startTime", "2030-01-01T%02d:00:00".formatted(hour));
        payload.put("endTime", "2030-01-01T%02d:00:00".formatted(hour + 2));
        payload.put("minPeople", 2);
        payload.put("maxPeople", max);
        return PATH + "/" + request(POST, PATH, host, payload, 0).required("id").asText();
    }

    private void state(String path, String token, int status, int room, int count) {
        var view = request(GET, path, token, null, 0);
        assertEquals(status, view.required("status").asInt(), "组局状态");
        assertEquals(room, view.required("roomStatus").asInt(), "房间状态");
        assertEquals(count, view.required("currentPeople").asInt());
        assertEquals(count, view.required("members").size());
    }

    @Test
    void fullQuitRejoinRestoresOneMembership() {
        String host = student("HNU"), guest = student("HNU");
        String path = publish(host, 10, 2);
        request(POST, path + "/join", guest, Map.of(), 0);
        state(path, host, 2, 2, 2);
        request(POST, path + "/quit", guest, Map.of(), 0);
        state(path, host, 1, 1, 1);
        request(POST, path + "/quit", guest, Map.of(), 40902);
        request(POST, path + "/join", guest, Map.of(), 0);
        state(path, host, 2, 2, 2);
        request(POST, path + "/cancel", host, Map.of(), 0);
        state(path, host, 5, 3, 2);
    }

    @Test
    void lv1LimitExcludesHostingAndCannotBeForced() {
        String guest = student("HNU");
        publish(guest, 16, 3);
        String first = publish(student("HNU"), 10, 3);
        String second = publish(student("HNU"), 12, 3);
        String third = publish(student("HNU"), 14, 3);
        request(POST, first + "/join", guest, Map.of(), 0);
        request(POST, second + "/join", guest, Map.of(), 0);
        request(POST, third + "/join", guest, Map.of("force", true), 40903);
        request(POST, first + "/quit", guest, Map.of(), 0);
        request(POST, third + "/join", guest, Map.of(), 0);
    }

    @Autowired JdbcTemplate jdbc;

    @Autowired Clock clock;

    @Test
    void attendanceArchivesPendingAtDeadlineWithoutPenalty() {
        String host = student("HNU"), guest = student("HNU");
        String path = publish(host, 12, 2);
        var view = request(POST, path + "/join", guest, null, 0);
        long guestId = view.required("members").get(1).required("userId").asLong();
        var deadline = java.time.LocalDateTime.parse(view.required("startTime").asText())
                .plusMinutes(view.required("attendanceWindowMinutes").asInt());
        now = deadline.atZone(clock.getZone()).toInstant().minusSeconds(1);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> state(path, host, 3, 2, 2));
        assertEquals(0, request(GET, path, host, null, 0).required("members").get(1).required("attendanceStatus").asInt());
        now = now.plusSeconds(1);
        request(PUT, path + "/attendance", host, Map.of("items", List.of(mark(guestId, 2))), 42201);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            var member = request(GET, path, guest, null, 0).required("members").get(1);
            assertEquals(1, member.required("attendanceStatus").asInt());
            assertEquals(deadline, java.time.LocalDateTime.parse(member.required("attendanceAt").asText()));
        });
        assertEquals(80, request(GET, "/api/user/profile", guest, null, 0).required("creditScore").asInt());
    }

    private Map<String, Object> mark(long id, int status) {
        return Map.of("userId", id, "attendanceStatus", status);
    }

    @Test
    void symmetricAttendanceCanBeRevisedAndChargesNoShowOnceAtSettlement() {
        now = Instant.parse("2030-01-01T06:00:00Z");
        String host = student("HNU"), guest = student("HNU"), other = student("HNU");
        var draft = draft("自习");
        draft.put("startTime", "2030-01-01T20:00:00");
        draft.put("endTime", "2030-01-01T21:30:00");
        String path = PATH + "/" + request(POST, PATH, host, draft, 0).required("id").asLong();
        String url = path + "/attendance";
        request(POST, path + "/join", guest, null, 0);
        var view = request(POST, path + "/join", other, null, 0);
        long id = view.required("members").get(1).required("userId").asLong();
        long present = view.required("members").get(2).required("userId").asLong();
        var absent = Map.of("items", List.of(mark(id, 2)));
        request(PUT, url, host, absent, 42201);
        var start = java.time.LocalDateTime.parse(view.required("startTime").asText()).atZone(clock.getZone()).toInstant();
        var here = Map.of("items", List.of(mark(present, 1)));
        now = start.minusSeconds(901);
        request(PUT, url, host, here, 42201);
        now = now.plusSeconds(1);
        request(PUT, url, host, absent, 42201);
        request(PUT, url, host, here, 0);
        request(POST, path + "/quit", other, null, 0);
        var rejoined = request(POST, path + "/join", other, null, 0);
        assertEquals(0, rejoined.at("/members/2/attendanceStatus").asInt(-1));
        assertFalse(rejoined.at("/members/2").hasNonNull("attendanceAt"));
        now = start;
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertEquals(3, request(GET, path, host, null, 0).required("status").asInt()));
        request(PUT, url, guest, absent, 40303);
        request(PUT, url, host, absent, 0);
        request(PUT, url, host, Map.of("items", List.of()), 40001);
        request(PUT, url, host, Map.of("items", List.of(mark(id, 3))), 40001);
        request(PUT, url, host, Map.of("items", List.of(mark(id, 1), mark(id, 1))), 40001);
        request(PUT, url, host, here, 0);
        now = start.plusSeconds(899);
        request(PUT, url, host, Map.of("items", List.of(mark(id, 2), mark(Long.MAX_VALUE, 1))), 40303);
        request(PUT, url, host, Map.of("items", List.of(mark(id, 1), mark(present, 2))), 0);
        request(PUT, url, host, here, 0);
        request(PUT, url, host, absent, 0);
        var members = request(GET, path, host, null, 0).required("members");
        assertEquals(2, members.get(1).required("attendanceStatus").asInt());
        assertEquals(1, members.get(2).required("attendanceStatus").asInt());
        assertFalse(request(GET, path, other, null, 0).required("members").get(1).hasNonNull("attendanceStatus"));
        now = start.plus(Duration.ofMinutes(15));
        request(PUT, url, host, absent, 42201);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            var archived = request(GET, path, host, null, 0).required("members");
            assertEquals(1, archived.get(0).required("attendanceStatus").asInt());
            assertEquals(2, archived.get(1).required("attendanceStatus").asInt());
        });
        String email = request(GET, "/api/user/profile", guest, null, 0).required("email").asText();
        now = start.plus(Duration.ofMinutes(90)).plus(Duration.ofHours(24)).minusSeconds(1);
        guest = login(email);
        assertEquals(80, request(GET, "/api/user/profile", guest, null, 0).required("creditScore").asInt());
        assertTrue(request(GET, "/api/credit/logs", guest, null, 0).required("records").isEmpty());
        assertFalse(request(GET, "/api/notifications", guest, null, 0).findValuesAsText("type").contains("ATTENDANCE_PENALTY"));
        now = now.plusSeconds(1);
        String settled = guest;
        await().untilAsserted(() -> assertEquals(70, request(GET, "/api/user/profile", settled, null, 0).required("creditScore").asInt()));
        var notices = request(GET, "/api/notifications", guest, null, 0);
        assertEquals(1, notices.required("records").findValuesAsText("type").stream().filter("ATTENDANCE_PENALTY"::equals).count());
        var records = request(GET, "/api/credit/logs", guest, null, 0).required("records");
        assertEquals(1, records.size());
        var entry = records.required(0);
        assertEquals("NO_SHOW", entry.required("reasonType").asText());
        assertEquals(-10, entry.required("changeVal").asInt());
        assertEquals(70, entry.required("balanceAfter").asInt());
        assertEquals(view.required("id"), entry.required("refGatheringId"));
    }

    @Test
    void creditAndFreezeApplyEvenWithForce() {
        String guest = student("HNU");
        String first = publish(student("HNU"), 10, 3);
        String second = publish(student("HNU"), 12, 3);
        long id = request(GET, publish(guest, 15, 3), guest, null, 0).required("initiatorId").asLong();
        // 信用模块尚无调整接口，只为本用例新注册的用户准备初始信用数据。
        jdbc.update("UPDATE `user` SET frozen_until='2030-01-01 09:00:00' WHERE id=?", id);
        var force = Map.of("force", true);
        request(POST, first + "/join", guest, force, 40304);
        jdbc.update("UPDATE `user` SET credit_score=59 WHERE id=?", id);
        now = BASE.plus(Duration.ofHours(1));
        request(POST, first + "/join", guest, force, 0);
        request(POST, second + "/join", guest, force, 40304);
    }

    @Test
    void fiveContendersForLastSeat() throws Exception {
        String host = student("HNU");
        String path = publish(host, 10, 2);
        var guests = java.util.stream.IntStream.range(0, 5).mapToObj(i -> student("HNU")).toList();
        var gate = new CyclicBarrier(5);
        var pool = Executors.newFixedThreadPool(5);
        try {
            var results = guests.stream().map(token -> pool.submit(() -> {
                var headers = new HttpHeaders();
                headers.setBearerAuth(token);
                gate.await(5, TimeUnit.SECONDS);
                var response = http.postForEntity(path + "/join", new HttpEntity<>(Map.of(), headers), JsonNode.class);
                int code = response.getBody().required("code").asInt();
                assertEquals(code == 0 ? 200 : 409, response.getStatusCode().value());
                return code;
            })).toList();
            var codes = new java.util.ArrayList<Integer>();
            for (var result : results) codes.add(result.get(10, TimeUnit.SECONDS));
            assertEquals(List.of(0, 40902, 40902, 40902, 40902), codes.stream().sorted().toList());
            state(path, host, 2, 2, 2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentPublishingDuringScanKeepsFutureRoomsOpen() throws Exception {
        String host = student("HNU");
        String due = publish(host, 10, 3);
        request(POST, due + "/join", student("HNU"), Map.of(), 0);
        var hosts = java.util.stream.IntStream.range(0, 4).mapToObj(i -> student("HNU")).toList();
        var gate = new CyclicBarrier(hosts.size(), () -> now = BASE.plus(Duration.ofHours(4)));
        var pool = Executors.newFixedThreadPool(hosts.size());
        try {
            var results = hosts.stream().map(token -> pool.submit(() -> {
                gate.await(5, TimeUnit.SECONDS);
                String path = publish(token, 16, 3);
                state(path, token, 1, 1, 1);
                return path;
            })).toList();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> state(due, host, 4, 2, 2));
            for (var result : results) state(result.get(10, TimeUnit.SECONDS), host, 1, 1, 1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void schedulerStartsCancelsAndDelaysReadOnlyForOneDay() {
        String host = student("HNU"), guest = student("HNU");
        String active = publish(host, 10, 3);
        String shortHanded = publish(student("HNU"), 10, 3);
        String overlap = publish(student("HNU"), 11, 3);
        request(POST, active + "/join", guest, Map.of(), 0);
        now = BASE.plus(Duration.ofHours(2));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            state(active, host, 3, 2, 2);
            state(shortHanded, host, 5, 3, 1);
        });
        request(POST, active + "/quit", guest, Map.of(), 40902);
        request(POST, active + "/cancel", host, Map.of(), 40902);
        request(POST, active + "/join", student("HNU"), Map.of("force", true), 40902);
        var data = request(POST, overlap + "/join", guest, Map.of(), 40901);
        assertEquals("周末一起去", data.required("conflicts").get(0).required("title").asText());
        request(POST, overlap + "/join", guest, Map.of("force", true), 0);
        now = BASE.plus(Duration.ofHours(4));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> state(active, host, 4, 2, 2));
        now = BASE.plus(Duration.ofHours(28)).minusSeconds(1);
        String viewer = student("HNU");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> state(overlap, viewer, 4, 2, 2));
        state(active, viewer, 4, 2, 2);
        now = now.plusSeconds(1);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> state(active, viewer, 4, 3, 2));
        state(overlap, viewer, 4, 2, 2);
    }

    @Test
    void publishInitializesHostAndOpenRoomVisibleInDetail() {
        String host = student("HNU");
        var draft = draft("约饭");
        draft.put("currentPeople", 7);
        draft.put("initiatorSchool", "CSU");
        var created = request(POST, PATH, host, draft, 0);
        var detail = request(GET, PATH + "/" + created.required("id").asLong(), host, null, 0);
        assertEquals(1, detail.required("status").asInt());
        assertEquals(1, detail.required("currentPeople").asInt());
        assertEquals(1, detail.required("roomStatus").asInt());
        assertEquals(3, detail.required("remainingPeople").asInt());
        assertEquals(120, detail.required("freeCancelMinutes").asInt());
        assertEquals(15, detail.required("attendanceWindowMinutes").asInt());
        assertTrue(detail.required("feedbackSummary").required("avgScore").isNull());
        assertEquals("GOOD", detail.required("creditLevel").asText());
        assertFalse(detail.has("initiatorScore"));
        assertEquals("HNU", detail.required("initiatorSchool").asText());
        assertEquals(28.1802, detail.required("lat").asDouble());
        assertEquals(112.9445, detail.required("lng").asDouble());
        var members = detail.required("members");
        assertEquals(1, members.size());
        assertEquals(detail.required("initiatorId"), members.get(0).required("userId"));
        assertEquals(1, members.get(0).required("role").asInt());
        assertEquals(1, members.get(0).required("verifyLevel").asInt());
        assertFalse(members.get(0).has("email"));
        request(GET, PATH + "/0", host, null, 40401);
    }
}
