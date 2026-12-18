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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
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
class GatheringIT {
    private static final String PATH = "/api/gatherings";
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        String secret = UUID.randomUUID().toString();
        registry.add("JWT_SECRET", () -> secret);
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean @Primary Clock clockForTest() {
            return Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneId.of("Asia/Shanghai"));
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
        Map.of("运动", 60, "桌游", 60, "出游", 90, "其他", 90, "自习", 30).forEach((category, minutes) -> {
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
        assertEquals(30, detail.required("attendanceWindowMinutes").asInt());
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
