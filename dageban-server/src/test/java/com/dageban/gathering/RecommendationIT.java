package com.dageban.gathering;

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
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"})
@DirtiesContext
class RecommendationIT {
    private static final String USERS = "/api/recommendations/users", SQUARE = "/api/gatherings";
    private static final String PASSWORD = UUID.randomUUID().toString(), ADMIN = UUID.randomUUID() + "@example.org";
    private static final String DB = "recommend_it_" + UUID.randomUUID().toString().replace("-", "");
    private static final String URL = System.getenv().getOrDefault("IT_DB_URL",
            "jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai");
    private static final Map<String,String> MAIL = new ConcurrentHashMap<>();
    @Autowired TestRestTemplate http;

    // 推荐总数与排名依赖整个候选集，复制空表以隔离其他用例。
    static void schema(boolean create) throws Exception {
        try (var connection = DriverManager.getConnection(URL, System.getenv().getOrDefault("IT_DB_USERNAME", "root"),
                System.getenv().getOrDefault("IT_DB_PASSWORD", "")); var sql = connection.createStatement()) {
            if (!create) {
                sql.execute("DROP DATABASE " + DB);
                return;
            }
            sql.execute("CREATE DATABASE " + DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            for (String table : List.of("user", "student_verify", "gathering", "gathering_member", "chat_room",
                    "chat_message", "review", "credit_log", "friendship", "post", "report", "notification",
                    "sensitive_word", "gathering_feedback", "gathering_block")) {
                sql.execute("CREATE TABLE " + DB + ".`" + table + "` LIKE `" + table + "`");
            }
        }
    }

    @DynamicPropertySource static void config(DynamicPropertyRegistry r) throws Exception {
        String isolated = URL.replaceFirst("/[^/?]+(?=\\?|$)", "/" + DB);
        if (isolated.equals(URL)) throw new IllegalStateException("无法隔离测试库");
        schema(true);
        String key = UUID.randomUUID().toString();
        r.add("spring.datasource.url", () -> isolated);
        r.add("JWT_SECRET", () -> key);
        r.add("ADMIN_EMAIL", () -> ADMIN);
        r.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration static class Seams {
        @Bean AutoCloseable cleanupSchema() { return () -> schema(false); }
        @Bean @Primary EmailSender mailbox() { return (email, subject, text) -> MAIL.put(email, text); }
    }

    JsonNode call(HttpMethod method, String path, String token, Object body, int code) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path);
        var json = response.getBody();
        assertNotNull(json);
        assertEquals(code, json.required("code").asInt(), path + json.path("message"));
        return json.required("data");
    }

    String student(String school, String nickname, String tag) {
        String email = UUID.randomUUID() + "@" + school.toLowerCase(Locale.ROOT) + ".edu.cn";
        call(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", school), 0);
        var code = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(code.find());
        call(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", school,
                "code", code.group(), "password", PASSWORD), 0);
        String token = call(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0).required("token").asText();
        call(PUT, "/api/user/profile", token, Map.of("nickname", nickname, "presetTags", List.of(tag),
                "customTags", List.of("周末见")), 0);
        return token;
    }

    long publish(String token, String tag, int scope, LocalDateTime start) {
        return call(POST, SQUARE, token, Map.of("category", "运动", "title", "周末一起运动", "locationName", "体育馆",
                "schoolScope", scope, "presetTags", List.of(tag), "startTime", start.toString(),
                "endTime", start.plusHours(2).toString()), 0).required("id").asLong();
    }

    @Test void recommendationsRankBeforePagingAndRespectVisibilityAndReports() {
        call(GET, USERS, null, null, 40101);
        String me = student("HNU", "看局同学", "羽毛球");
        call(GET, USERS + "?size=101", me, null, 40001);
        String other = student("HNU", "篮球同学", "篮球");
        String match = student("CSU", "球友同学", "羽毛球");
        String hidden = student("CSU", "本校同学", "英语");
        var start = LocalDateTime.now().plusDays(3).withNano(0);
        long first = publish(other, "篮球", 2, start);
        long best = publish(match, "羽毛球", 2, start.plusHours(1));
        publish(hidden, "羽毛球", 1, start);
        var users = call(GET, USERS, me, null, 0);
        assertEquals(3, users.required("total").asInt());
        var top = users.at("/records/0");
        assertEquals("球友同学", top.required("nickname").asText());
        assertEquals("GOOD", top.required("creditLevel").asText());
        assertEquals(1, top.required("commonTags").size());
        assertEquals("羽毛球", top.at("/commonTags/0").asText());
        assertEquals(best, top.at("/gathering/id").asLong());
        assertTrue(users.findValues("creditScore").isEmpty());
        for (var user : users.required("records")) {
            if (user.path("nickname").asText().equals("本校同学")) assertFalse(user.path("gathering").isObject());
        }
        String sort = SQUARE + "?sort=recommend&size=1";
        var page = call(GET, sort, me, null, 0);
        assertEquals(2, page.required("total").asInt());
        assertEquals(best, page.at("/records/0/id").asLong());
        assertTrue(Set.of(1, 2).contains(page.at("/records/0/recommendReasons").size()));
        assertTrue(page.findValues("initiatorScore").isEmpty());
        assertEquals(first, call(GET, sort + "&page=2", me, null, 0).at("/records/0/id").asLong());
        call(POST, SQUARE + "/" + best + "/join", me, Map.of("force", false), 0);
        var remaining = call(GET, sort, me, null, 0);
        assertEquals(1, remaining.required("total").asInt());
        assertTrue(remaining.at("/records/0/timeConflict").asBoolean());
        call(POST, "/api/reports", me, Map.of("targetType", 2, "targetId", top.required("userId").asLong(),
                "gatheringId", best, "reason", "广告推销"), 0);
        assertEquals(2, call(GET, USERS, match, null, 0).required("total").asInt());
    }
}
