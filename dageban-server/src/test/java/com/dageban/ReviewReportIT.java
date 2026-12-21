package com.dageban;

import com.dageban.seam.EmailSender;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gathering.scan-delay-ms=30", "spring.datasource.url=${IT_DB_URL:jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai}",
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"})
class ReviewReportIT {
    static final String ADMIN = UUID.randomUUID() + "@example.org", PASSWORD = UUID.randomUUID().toString();
    static final Map<String,String> MAIL = new ConcurrentHashMap<>();
    static volatile Instant now = Instant.parse("2035-01-01T00:00:00Z");
    static final String G = "/api/gatherings/", R = "/api/reviews", A = "/api/admin/reports", P = "/api/reports";
    @LocalServerPort int port;
    @Autowired TestRestTemplate http;
    @Autowired Clock clock;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        String secret = UUID.randomUUID().toString();
        registry.add("JWT_SECRET", () -> secret);
        registry.add("ADMIN_EMAIL", () -> ADMIN);
        registry.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration
    static class Seams {
        @Bean @Primary Clock testClock() {
            return new Clock() {
                public Instant instant() { return now; }
                public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
                public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
            };
        }
        @Bean @Primary EmailSender mailbox() { return (email, subject, text) -> MAIL.put(email, text); }
    }

    JsonNode call(HttpMethod method, String path, String token, Object body, int code) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path + response);
        assertEquals(code, response.getBody().required("code").asInt(), path);
        return response.getBody().required("data");
    }
    JsonNode get(String path, String token) { return call(GET, path, token, null, 0); }
    String login(String email) {
        return call(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0).required("token").asText();
    }
    String student() {
        String email = UUID.randomUUID() + "@hnu.edu.cn";
        call(POST, "/api/auth/email-code", null, Map.of("email", email, "schoolCode", "HNU"), 0);
        var code = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(code.find());
        call(POST, "/api/auth/register", null, Map.of("email", email, "schoolCode", "HNU", "code", code.group(), "password", PASSWORD), 0);
        return login(email);
    }
    long id(String user) { return get("/api/user/profile", user).required("id").asLong(); }
    int score(String user) { return get("/api/user/profile", user).required("creditScore").asInt(); }
    long gather(String host, String... guests) {
        var start = LocalDateTime.now(clock).plusMinutes(60);
        long g = call(POST, "/api/gatherings", host, Map.of("category", "约饭", "title", "午餐", "locationName", "食堂",
                "maxPeople", 8, "startTime", start.toString(), "endTime", start.plusHours(1).toString()), 0).required("id").asLong();
        for (String guest : guests) call(POST, G + g + "/join", guest, Map.of(), 0);
        return g;
    }
    void advance(long minutes, long g, String host, int status) {
        now = now.plus(Duration.ofMinutes(minutes));
        await().untilAsserted(() -> assertEquals(status, get(G + g, host).required("status").asInt()));
    }

    @Test
    void tc10ConcurrentRatingsAndLateTag() {
        String host = student(), outsider = student();
        String[] guests = {student(), student(), student(), student()};
        long g = gather(host, guests), uid = id(host);
        var good = Map.of("gatheringId", g, "toUserId", uid, "rating", 5);
        call(POST, R, guests[0], good, 42201);
        advance(120, g, host, 4);
        call(POST, R, outsider, good, 40303);
        call(POST, R, host, good, 40001);
        Arrays.stream(guests).parallel().forEach(user -> call(POST, R, user, good, 0));
        call(POST, R, guests[0], good, 40904);
        assertEquals(80, score(host));
        String reviews = "/api/users/" + uid + "/reviews?size=1";
        assertEquals(0, get(reviews, outsider).required("total").asInt());
        long late = id(guests[0]);
        call(POST, R, host, Map.of("gatheringId", g, "toUserId", late, "rating", 3, "tags", List.of("迟到")), 0);
        assertEquals(80, score(guests[0]));
        String card = "/api/users/" + late;
        assertTrue(get(card, outsider).required("tagCounts").isEmpty());
        String feedback = G + g + "/feedback";
        var body = Map.of("overallScore",5,"tags",List.of("组织给力"),"tagMatch",1,"wantAgain",1);
        call(POST, feedback, host, body, 40303);
        call(POST, feedback, outsider, body, 40303);
        call(POST, feedback, guests[0], Map.of("overallScore",6), 40001);
        call(POST, feedback, guests[0], body, 0);
        call(POST, feedback, guests[0], body, 40904);
        assertEquals(0, get(feedback, host).required("total").asInt());
        String owner = email(host), member = email(guests[1]);
        now = now.plus(Duration.ofHours(24));
        String fresh = login(owner), viewer = login(member);
        call(POST, R, viewer, Map.of("gatheringId", g, "toUserId", late, "rating", 2), 42201);
        call(POST, feedback, viewer, body, 42201);
        await().untilAsserted(() -> assertEquals(85, score(fresh)));
        var published = get(reviews, viewer);
        assertEquals(4, published.required("total").asInt());
        assertEquals(5, published.at("/records/0/rating").asInt());
        assertFalse(published.at("/records/0").has("fromUserId"));
        assertEquals(1, get(card, viewer).at("/tagCounts/迟到").asInt());
        assertEquals("迟到", get(card + "/reviews", fresh).at("/records/0/tags/0").asText());
        var activity = get(feedback, fresh);
        assertEquals(1, activity.required("total").asInt());
        assertEquals(5, activity.at("/records/0/overallScore").asInt());
        assertFalse(activity.at("/records/0").has("userId"));
        var recent = get(card, viewer).at("/recentGatherings/0");
        assertEquals("EXCELLENT", recent.required("feedbackGrade").asText());
        assertFalse(recent.has("locationName") || recent.has("members"));
    }

    String email(String token) {
        return get("/api/user/profile", token).required("email").asText();
    }

    Map<String,Object> claim(long g, long host) {
        return Map.of("targetType", 2, "targetId", host, "gatheringId", g, "reason", "局主爽约，误标申诉");
    }
    long file(String guest, Object claim) {
        return call(POST, P, guest, claim, 0).required("id").asLong();
    }
    Map<String,Object> decision(boolean refund) {
        return Map.of("status", 1, "adminRemark", "已核查", "wrongNoShow", refund);
    }
    @Test
    void tc11EvidenceAndRacingDecision() {
        String host = student(), guest = student(), admin = login(ADMIN), outsider = student();
        long g = gather(host, guest), uid = id(host);
        var socket = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(
                URI.create("ws://127.0.0.1:" + port + "/ws/chat/" + g + "?token=" + host), new WebSocket.Listener() {}).join();
        try {
            for (int i=0; i<21; i++) socket.sendText("{\"type\":\"TEXT\",\"content\":\"集合" + i + "\",\"clientMsgId\":\"" + i + "\"}",true).join();
            socket.sendText("""
                    {"type":"LOCATION","content":"南门","clientMsgId":"22","extra":{"poiId":"A1","name":"南门","address":"南门路","lat":28.18,"lng":112.94}}
                    """,true).join();
            await().untilAsserted(() -> assertEquals(22, get(G + g + "/messages?limit=100", guest).size()));
        } finally { socket.abort(); }
        advance(120, g, host, 4);
        call(GET, G + g + "/messages", admin, null, 40303);
        call(GET, G + g + "/messages", outsider, null, 40303);
        var claim = claim(g, uid);
        call(POST, P, outsider, claim, 40303);
        long report = file(guest, claim);
        call(POST, P, guest, claim, 40904);
        String path = A + "/" + report;
        call(GET, A, guest, null, 40303);
        call(GET, path + "/context", guest, null, 40303);
        call(PUT, path + "/handle", guest, decision(true), 40303);
        assertEquals(report, get(A + "?status=0", admin).at("/records/0/id").asLong());
        var ctx = get(path + "/context", admin);
        assertEquals(g, ctx.at("/gathering/id").asLong());
        var messages = ctx.required("messages");
        assertEquals(22, messages.size());
        for (int i=1; i<22; i++) assertTrue(messages.get(i).get("id").asLong() > messages.get(i-1).get("id").asLong());
        assertEquals("A1", messages.at("/21/extra/poiId").asText());
        call(PUT, path + "/handle", admin, decision(true), 40902);
        var jobs = java.util.stream.IntStream.range(0, 2).mapToObj(i -> CompletableFuture.supplyAsync(() -> {
            HttpHeaders h = new HttpHeaders();
            h.setBearerAuth(admin);
            return http.exchange(path + "/handle", PUT, new HttpEntity<>(decision(false), h), JsonNode.class).getBody().required("code").asInt();
        })).toList();
        assertEquals(List.of(0,40902), jobs.stream().map(CompletableFuture::join).sorted().toList());
        assertEquals(65, score(host));
        assertEquals(80, score(guest));
        assertTrue(get("/api/notifications", guest).findValuesAsText("type").contains("REPORT_RESULT"));
        var msg = Map.of("targetType", 4, "targetId", messages.at("/0/id").asLong(), "gatheringId", g, "reason", "消息违规");
        long rejected = file(guest, msg);
        call(PUT, A + "/" + rejected + "/handle", admin, Map.of("status",2,"adminRemark","驳回"), 0);
        String owner = get("/api/user/profile", host).required("email").asText();
        String member = get("/api/user/profile", guest).required("email").asText();
        now = now.plus(Duration.ofHours(48));
        String refreshed = login(member);
        await().untilAsserted(() -> assertEquals(82, score(refreshed)));
        assertEquals(65, score(login(owner)));
    }

    @Test
    void absenceRequiresStrictMajorityAndDoesNotStackWithHostMark() {
        String host = student(), a = student(), b = student(), c = student();
        long g = gather(host, a, b, c);
        advance(60, g, host, 3);
        call(PUT, G + g + "/attendance", host, Map.of("items", List.of(Map.of("userId", id(a), "attendanceStatus", 2))), 0);
        advance(60, g, host, 4);
        for (String voter : List.of(b, c)) {
            for (String target : List.of(host, a)) {
                call(POST, R, voter, Map.of("gatheringId", g, "toUserId", id(target), "rating", 1, "absent", true), 0);
            }
        }
        call(POST, R, host, Map.of("gatheringId", g, "toUserId", id(b), "rating", 1, "absent", true), 0);
        String owner = email(host), marked = email(a), minority = email(b);
        now = now.plus(Duration.ofHours(24));
        String fresh = login(owner);
        await().untilAsserted(() -> assertEquals(70, score(fresh)));
        assertEquals(70, score(login(marked)));
        assertEquals(82, score(login(minority)));
        assertEquals(2, get(G + g, fresh).at("/members/0/attendanceStatus").asInt());
    }

    @Test
    void onlyExplicitMislabelRefundsOnce() {
        String host = student(), admin = login(ADMIN), a = student(), b = student();
        long g = gather(host, a, b);
        advance(61, g, host, 3);
        call(PUT, G + g + "/attendance", host, Map.of("items", List.of(Map.of("userId",id(a),"attendanceStatus",2),
                Map.of("userId",id(b),"attendanceStatus",2))), 0);
        assertEquals(80, score(a));
        advance(59, g, host, 4);
        var claim = claim(g, id(host));
        String path = A + "/" + file(a, claim) + "/handle";
        call(PUT, path, admin, decision(true), 0);
        call(PUT, path, admin, decision(true), 40902);
        String after = A + "/" + file(b, claim) + "/handle";
        assertEquals(80, score(a));
        assertEquals(80, score(b));
        assertEquals(1, get(G + g, host).at("/members/1/attendanceStatus").asInt());
        String ea = email(a), eb = email(b);
        now = now.plus(Duration.ofHours(24));
        String restored = login(ea), penalized = login(eb);
        await().untilAsserted(() -> assertEquals(70, score(penalized)));
        assertEquals(82, score(restored));
        assertFalse(get("/api/credit/logs", restored).findValuesAsText("reasonType").contains("REPORT_REFUND"));
        call(PUT, after, login(ADMIN), decision(true), 0);
        assertEquals(80, score(penalized));
        assertEquals("REPORT_REFUND", get("/api/credit/logs", penalized).at("/records/0/reasonType").asText());
    }

    @Test
    void creditClipsAtBothBounds() {
        String host = student(), admin = login(ADMIN);
        String[] guests = {student(),student(),student(),student(),student(),student()};
        long g = gather(host, guests);
        advance(120, g, host, 4);
        for (String guest : guests) {
            long report = file(guest, claim(g, id(host)));
            call(PUT, A + "/" + report + "/handle", admin, decision(false), 0);
        }
        assertEquals(0, score(host));
        assertEquals(-5, get("/api/credit/logs", host).at("/records/0/changeVal").asInt());
        String winner = guests[0];
        String email = get("/api/user/profile", winner).required("email").asText();
        for (int i=0; i<10; i++) {
            long next = gather(winner, student());
            advance(120, next, winner, 4);
        }
        now = now.plus(Duration.ofHours(48));
        String fresh = login(email);
        await().untilAsserted(() -> assertEquals(11, get("/api/credit/logs", fresh).required("total").asInt()));
        assertEquals(101, score(fresh));
        assertEquals("EXCELLENT", get("/api/user/profile", fresh).required("creditLevel").asText());
    }
}
