package com.dageban;

import com.dageban.seam.EmailSender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gathering.scan-delay-ms=20", "spring.datasource.username=${IT_DB_USERNAME:root}",
        "spring.datasource.password=${IT_DB_PASSWORD:}", "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=${IT_REDIS_PORT:16379}", "WS_ALLOWED_ORIGINS=http://localhost:5173,capacitor://localhost"
})
@DirtiesContext
@ExtendWith(OutputCaptureExtension.class)
class RealtimeIT {
    private static final Instant BASE = Instant.parse("2030-01-01T00:00:00Z");
    private static volatile Instant now = BASE;
    private static final String SCHEMA = "realtime_it_" + UUID.randomUUID().toString().replace("-", "");
    private static final String URL = System.getenv().getOrDefault("IT_DB_URL",
            "jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai");
    private static final String ADMIN = UUID.randomUUID() + "@example.org";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final Map<String, String> MAIL = new ConcurrentHashMap<>();
    private static final String NOTICES = "/api/notifications";
    private static final String UPLOAD = "/api/files/upload";
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    @TempDir static Path uploads;
    @LocalServerPort int port;
    @Autowired TestRestTemplate http;
    @Autowired ObjectMapper json;
    private final List<Peer> peers = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static void schema(boolean create) throws Exception {
        try (var connection = DriverManager.getConnection(URL, System.getenv().getOrDefault("IT_DB_USERNAME", "root"),
                System.getenv().getOrDefault("IT_DB_PASSWORD", "")); var sql = connection.createStatement()) {
            if (!create) {
                sql.execute("DROP DATABASE " + SCHEMA);
                return;
            }
            sql.execute("CREATE DATABASE " + SCHEMA + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            for (String table : List.of("user", "student_verify", "gathering", "gathering_member", "chat_room",
                    "chat_message", "sensitive_word", "notification", "gathering_block", "credit_log",
                    "review", "report", "gathering_feedback")) {
                sql.execute("CREATE TABLE " + SCHEMA + ".`" + table + "` LIKE `" + table + "`");
            }
        }
    }

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) throws Exception {
        String isolated = URL.replaceFirst("/[^/?]+(?=\\?|$)", "/" + SCHEMA);
        if (isolated.equals(URL)) throw new IllegalStateException("无法隔离测试库");
        schema(true);
        registry.add("spring.datasource.url", () -> isolated);
        registry.add("UPLOAD_DIR", () -> uploads.toString());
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
        @Bean AutoCloseable cleanupSchema() { return () -> schema(false); }
        @Bean @Primary EmailSender mailbox() { return (recipient, subject, content) -> MAIL.put(recipient, content); }
    }

    @AfterEach void cleanup(CapturedOutput output) throws Exception {
        for (var peer : peers) peer.close();
        now = BASE;
        assertFalse(output.getAll().contains("?token="));
        assertFalse(output.getAll().contains("Unexpected error occurred"));
        assertFalse(output.getAll().contains("afterCompletion threw exception"));
    }

    private JsonNode request(HttpMethod method, String path, String token, Object body, int code) {
        var headers = new HttpHeaders();
        headers.setContentType(path.equals(UPLOAD) ? MediaType.MULTIPART_FORM_DATA : MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path);
        var result = response.getBody();
        assertNotNull(result);
        assertEquals(code, result.required("code").asInt(), path);
        return result.required("data");
    }

    private String login(String email) {
        return request(POST, "/api/auth/login", null, Map.of("email", email, "password", PASSWORD), 0).required("token").asText();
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

    private String publish(String host, int max, int scope) {
        return request(POST, "/api/gatherings", host, Map.of("category", "运动", "title", "晨跑", "locationName", "南门",
                "startTime", "2030-01-01T10:00:00", "endTime", "2030-01-01T12:00:00", "schoolScope", scope,
                "maxPeople", max), 0).required("id").asText();
    }

    private String path(String id) { return "/api/gatherings/" + id; }
    private String history(String id) { return path(id) + "/messages"; }

    private class Peer implements WebSocket.Listener {
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        final StringBuilder parts = new StringBuilder();
        WebSocket socket;

        public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
            parts.append(text);
            if (last) {
                inbox.add(parts.toString());
                parts.setLength(0);
            }
            ws.request(1);
            return null;
        }
        public CompletionStage<?> onClose(WebSocket ws, int status, String reason) {
            closed.complete(status);
            return null;
        }
        public void onError(WebSocket ws, Throwable ex) { closed.completeExceptionally(ex); }
        void send(Object frame) throws Exception {
            socket.sendText(json.writeValueAsString(frame), true).get(3, TimeUnit.SECONDS);
        }
        JsonNode next(String type) throws Exception {
            String text = inbox.poll(5, TimeUnit.SECONDS);
            assertNotNull(text, "未收到 " + type);
            var frame = json.readTree(text);
            assertEquals(type, frame.required("type").asText(), text);
            return frame;
        }
        void ping() throws Exception {
            send(Map.of("type", "PING"));
            assertEquals(now.toEpochMilli(), next("PONG").required("ts").asLong());
        }
        void terminal(String type, String reason) throws Exception {
            assertEquals(reason, next(type).required("reason").asText());
            assertNotEquals(1006, closed.get(5, TimeUnit.SECONDS));
            assertTrue(inbox.isEmpty());
        }
        void close() throws Exception {
            if (!closed.isDone()) socket.sendClose(1000, "").get(3, TimeUnit.SECONDS);
            closed.get(3, TimeUnit.SECONDS);
        }
        JsonNode notice(String type) throws Exception {
            var data = next("NOTIFY").required("data");
            assertEquals(6, data.size());
            assertEquals(type, data.required("notifyType").asText());
            return data;
        }
        JsonNode text(String content, int role) throws Exception {
            send(Map.of("type", "TEXT", "content", content, "clientMsgId", "本地编号", "roleTag", 4, "senderId", -1));
            var data = next("MESSAGE").required("data");
            assertEquals(11, data.size());
            assertEquals(role, data.required("roleTag").asInt());
            assertTrue(data.required("senderId").asLong() > 0);
            assertEquals("本地编号", data.required("clientMsgId").asText());
            assertEquals(content, data.required("content").asText());
            return data;
        }
        void readOnly() throws Exception {
            send(Map.of("type", "TEXT", "content", "不能写入", "clientMsgId", "1"));
            var frame = next("ERROR");
            assertEquals(40303, frame.required("code").asInt());
            assertEquals("聊天室已转为只读", frame.required("message").asText());
        }
    }

    private Peer connect(String channel, String token, String origin, int status) throws Exception {
        var peer = new Peer();
        var builder = CLIENT.newWebSocketBuilder();
        if (origin != null) builder.header("Origin", origin);
        var uri = URI.create("ws://127.0.0.1:" + port + "/ws/" + channel + (token == null ? "" : "?token=" + token));
        try {
            peer.socket = builder.buildAsync(uri, peer).get(5, TimeUnit.SECONDS);
            peers.add(peer);
            assertEquals(101, status);
            peer.ping();
            return peer;
        } catch (ExecutionException e) {
            var failure = assertInstanceOf(WebSocketHandshakeException.class, e.getCause());
            assertEquals(status, failure.getResponse().statusCode(), channel);
            return null;
        }
    }
    private Peer notifyPeer(String token) throws Exception { return connect("notify", token, null, 101); }
    private Peer chat(String id, String token) throws Exception { return connect("chat/" + id, token, null, 101); }

    private void rejected(Peer peer, String type, String content, int expected) throws Exception {
        peer.send(Map.of("type", type, "content", content, "clientMsgId", "拒绝"));
        assertEquals(expected, peer.next("ERROR").required("code").asInt());
    }

    @Test void guestBudgetSurvivesRecallAndSpansRooms() throws Exception {
        String guest = student("HNU");
        for (int i = 0; i < 6; i++) {
            String id = publish(student("HNU"), 3, 2);
            var peer = chat(id, guest);
            if (i == 0) {
                rejected(peer, "IMAGE", "图", 40303);
                rejected(peer, "LOCATION", "位置", 40303);
                rejected(peer, "TEXT", "字".repeat(201), 40001);
            }
            for (int j = 0; j < 5; j++) {
                var msg = peer.text("字".repeat(200), 3);
                if (j == 0) {
                    request(POST, history(id) + "/" + msg.get("id") + "/recall", guest, null, 0);
                    assertFalse(peer.next("RECALL").required("data").required("recalledByInitiator").asBoolean());
                    rejected(peer, "TEXT", "重复", 42901);
                }
                now = now.plusSeconds(5);
            }
            rejected(peer, "TEXT", "第六条", 42901);
            peer.close();
        }
        var last = chat(publish(student("HNU"), 3, 2), guest);
        rejected(last, "TEXT", "第三十一条", 42901);
        now = BASE.plusSeconds(3600);
        last.text("恢复", 3);
    }

    @Test void onlyHostCanRecallOthersAfterTwoMinutes() throws Exception {
        String host = student("HNU"), member = student("HNU"), id = publish(host, 3, 2);
        request(POST, path(id) + "/join", member, Map.of(), 0);
        var sender = chat(id, member);
        var owner = chat(id, host);
        sender.send(Map.of("type", "LOCATION", "content", "南门", "clientMsgId", "位置", "extra",
                Map.of("poiId", "A1", "name", "南门", "address", "南门路", "lat", 28.18, "lng", 112.94)));
        var msg = sender.next("MESSAGE").required("data");
        owner.next("MESSAGE");
        String recall = history(id) + "/" + msg.get("id") + "/recall";
        request(POST, recall, student("HNU"), null, 40303);
        now = now.plusSeconds(121);
        request(POST, recall, member, null, 42201);
        request(POST, recall, host, null, 0);
        var event = sender.next("RECALL").required("data");
        assertEquals(event, owner.next("RECALL").required("data"));
        assertEquals(msg.get("id"), event.required("messageId"));
        assertTrue(event.required("recalledByInitiator").asBoolean());
        assertEquals(request(GET, path(id), host, null, 0).get("initiatorId"), event.required("recalledBy"));
        assertFalse(event.required("recalledAt").isNull());
        request(POST, recall, host, null, 40902);
        var row = request(GET, history(id), member, null, 0).get(0);
        assertTrue(row.required("recalled").asBoolean());
        assertTrue(row.required("recalledByInitiator").asBoolean());
        assertTrue(row.required("content").isNull());
        assertTrue(row.required("extra").isNull());
        now = BASE.plus(Duration.ofHours(4));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertEquals(4, request(GET, path(id), host, null, 0).required("status").asInt()));
        var report = request(POST, "/api/reports", member, Map.of("targetType", 2,
                "targetId", event.get("recalledBy"), "gatheringId", Long.parseLong(id), "reason", "核查撤回记录"), 0);
        var evidence = request(GET, "/api/admin/reports/" + report.get("id") + "/context", login(ADMIN), null, 0)
                .required("messages").get(0);
        assertEquals("南门", evidence.required("content").asText());
        assertEquals("A1", evidence.at("/extra/poiId").asText());
        assertTrue(evidence.required("recalled").asBoolean());
        assertEquals(event.get("recalledBy"), evidence.required("recalledBy"));
        assertEquals(event.get("recalledAt"), evidence.required("recalledAt"));
    }

    private void race(String url, String host, Object body, int duplicate) throws Exception {
        var gate = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> call = () -> {
                var headers = new HttpHeaders();
                headers.setBearerAuth(host);
                gate.await(5, TimeUnit.SECONDS);
                return http.exchange(url, POST, new HttpEntity<>(body, headers), JsonNode.class)
                        .getBody().required("code").asInt();
            };
            var first = pool.submit(call);
            var second = pool.submit(call);
            assertEquals(List.of(0, duplicate), java.util.stream.Stream.of(first.get(10, TimeUnit.SECONDS),
                    second.get(10, TimeUnit.SECONDS)).sorted().toList());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test void recallAcceptsExactTwoMinuteBoundaryAndRejectsOtherRoom() throws Exception {
        String host = student("HNU"), member = student("HNU"), id = publish(host, 3, 2);
        request(POST, path(id) + "/join", member, Map.of(), 0);
        String other = publish(student("HNU"), 3, 2);
        var peer = chat(id, member);
        var first = peer.text("两分钟内", 2);
        now = now.plusSeconds(120);
        request(POST, history(id) + "/" + first.get("id") + "/recall", member, null, 0);
        peer.next("RECALL");
        var second = peer.text("超过边界", 2);
        now = now.plusSeconds(121);
        request(POST, history(id) + "/" + second.get("id") + "/recall", member, null, 42201);
        var otherPeer = chat(other, member);
        request(POST, history(other) + "/" + first.get("id") + "/recall", member, null, 40303);
        otherPeer.close();
    }

    @Test void concurrentModerationCommitsOnceAndCannotRemoveAfterStart() throws Exception {
        String host = student("HNU"), id = publish(host, 2, 2), member = student("HNU");
        request(POST, path(id) + "/join", member, Map.of(), 0);
        var peer = chat(id, member);
        var notices = notifyPeer(member);
        var msg = peer.text("集合时间", 2);
        var target = Map.of("userId", msg.required("senderId"));
        race(history(id) + "/" + msg.get("id") + "/recall", host, null, 40902);
        peer.next("RECALL");
        peer.ping();
        race(path(id) + "/blocks", host, target, 40904);
        peer.terminal("ROOM_LOCKED", "BLOCKED");
        assertEquals(Long.parseLong(id), notices.notice("GATHERING_REMOVED").required("refId").asLong());
        String replacement = student("HNU");
        request(POST, path(id) + "/join", replacement, Map.of(), 0);
        var next = chat(id, replacement).text("已报名", 2);
        now = BASE.plus(Duration.ofHours(2));
        request(POST, path(id) + "/blocks", host, Map.of("userId", next.get("senderId")), 40902);
        request(GET, history(id), replacement, null, 0);
    }

    @Test void blockDisconnectsEveryTabAndReleasesMemberSeat() throws Exception {
        for (boolean joined : List.of(false, true)) {
            String host = student("HNU"), guest = student("CSU"), id = publish(host, 2, 2);
            String block = path(id) + "/blocks";
            if (joined) request(POST, path(id) + "/join", guest, Map.of(), 0);
            var tab = chat(id, guest);
            var msg = tab.text("保留记录", joined ? 2 : 3);
            var other = chat(id, guest);
            var body = Map.of("userId", msg.get("senderId"));
            request(POST, block, guest, body, 40303);
            request(POST, block, host, Map.of("userId", request(GET, path(id), host, null, 0).get("initiatorId")), 40001);
            request(POST, block, host, body, 0);
            tab.terminal("ROOM_LOCKED", "BLOCKED");
            other.terminal("ROOM_LOCKED", "BLOCKED");
            request(POST, block, host, body, 40904);
            request(GET, history(id), guest, null, 40303);
            request(POST, path(id) + "/join", guest, Map.of(), 40303);
            connect("chat/" + id, guest, null, 403);
            assertEquals(msg.get("id"), request(GET, history(id), host, null, 0).get(0).get("id"));
            String replacement = student("HNU");
            chat(id, replacement);
            request(POST, path(id) + "/join", replacement, Map.of(), 0);
        }
    }

    @Test void limitedAndFrozenGuestsCannotConsult() throws Exception {
        String host = student("HNU"), id = publish(host, 4, 2), admin = login(ADMIN);
        var uid = request(GET, path(id), host, null, 0).required("initiatorId");
        var members = List.of(student("HNU"), student("HNU"), student("HNU"));
        for (String member : members) request(POST, path(id) + "/join", member, Map.of(), 0);
        now = BASE.plus(Duration.ofHours(4));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertEquals(4, request(GET, path(id), host, null, 0).required("status").asInt()));
        String next = request(POST, "/api/gatherings", student("HNU"), Map.of("category", "运动", "title", "午后跑步",
                "locationName", "南门", "startTime", "2030-01-01T15:00:00", "endTime", "2030-01-01T17:00:00",
                "schoolScope", 2, "maxPeople", 3), 0).required("id").asText();
        var peer = chat(next, host);
        for (int i = 0; i < members.size(); i++) {
            var report = request(POST, "/api/reports", members.get(i), Map.of("targetType", 2, "targetId", uid,
                    "gatheringId", Long.parseLong(id), "reason", "广告推销"), 0);
            request(PUT, "/api/admin/reports/" + report.get("id") + "/handle", admin,
                    Map.of("status", 1, "adminRemark", "已核查", "wrongNoShow", false), 0);
            if (i >= 1) rejected(peer, "TEXT", "咨询", 40304);
        }
    }

    @Test void thirdVoluntaryQuitStartsFullHourCooldown() {
        String member = student("CSU");
        for (int i = 0; i < 3; i++) {
            String id = publish(student("HNU"), 3, 2);
            request(POST, path(id) + "/join", member, Map.of(), 0);
            request(POST, path(id) + "/quit", member, null, 0);
            now = now.plusSeconds(10);
        }
        String join = path(publish(student("HNU"), 3, 2)) + "/join";
        now = BASE.plusSeconds(3619);
        request(POST, join, member, Map.of(), 42901);
        now = now.plusSeconds(1);
        request(POST, join, member, Map.of(), 0);
    }

    @Test void onlyStudentsAndAllowedOriginsCanUpgrade() throws Exception {
        String host = student("HNU"), outsider = student("CSU"), admin = login(ADMIN);
        String id = publish(host, 3, 1);
        for (String channel : List.of("notify", "chat/" + id)) {
            connect(channel, null, null, 401);
            connect(channel, "invalid", null, 401);
            connect(channel, admin, null, 403);
            connect(channel, host, "https://unknown.invalid", 403);
            connect(channel, host, "http://localhost:5173", 101);
            connect(channel, host, "capacitor://localhost", 101);
            connect(channel, host, "http://127.0.0.1:" + port, 101);
        }
        connect("chat/" + id, outsider, null, 403);
        request(GET, history(id), outsider, null, 40303);
        request(GET, history(id), admin, null, 40303);
        request(GET, history(id), null, null, 40101);
    }

    @Test void verificationNoticeIsPrivatePersistentAndReadOnlyByOwner() throws Exception {
        String user = student("HNU"), other = student("CSU");
        var owner = notifyPeer(user);
        var stranger = notifyPeer(other);
        var submission = request(POST, "/api/verify/chsi", user, Map.of("consent", true,
                "code", UUID.randomUUID().toString().replace("-", "").substring(0, 12)), 0);
        request(POST, "/api/admin/verifies/" + submission.get("id") + "/approve", login(ADMIN), Map.of("gender", 1), 0);
        var notice = owner.notice("VERIFY_RESULT");
        assertEquals(submission.get("id"), notice.required("refId"));
        owner.ping();
        stranger.ping();
        var ids = Map.of("ids", List.of(notice.required("id").asLong()));
        request(PUT, NOTICES + "/read", other, ids, 0);
        var page = request(GET, NOTICES, user, null, 0);
        assertEquals(1, page.required("total").asInt());
        var row = page.required("records").get(0);
        for (String key : List.of("id", "title", "content", "createdAt", "refId")) assertEquals(row.required(key), notice.required(key));
        assertEquals(0, row.required("isRead").asInt());
        request(PUT, NOTICES + "/read", user, Map.of("ids", List.of()), 40001);
        for (int i = 0; i < 2; i++) assertTrue(request(PUT, NOTICES + "/read", user, ids, 0).isNull());
        assertEquals(1, request(GET, NOTICES, user, null, 0).at("/records/0/isRead").asInt());
    }

    @Test void banClosesEveryConnectionAndBlocksReentry() throws Exception {
        String host = student("HNU"), admin = login(ADMIN);
        String id = publish(host, 3, 2);
        String status = "/api/admin/users/" + request(GET, path(id), host, null, 0).get("initiatorId") + "/status";
        var targets = List.of(notifyPeer(host), notifyPeer(host), chat(id, host));
        try {
            request(PUT, status, admin, Map.of("status", 2), 0);
            for (var peer : targets) peer.terminal("KICKED", "BANNED");
            connect("notify", host, null, 403);
            connect("chat/" + id, host, null, 403);
            request(GET, history(id), host, null, 40301);
        } finally {
            request(PUT, status, admin, Map.of("status", 1), 0);
        }
    }

    @Test void fullAndCancelNotifyCurrentMembersOnceAndSupportOfflineFetch() throws Exception {
        String host = student("HNU"), member = student("CSU"), other = student("HNU");
        String id = publish(host, 2, 2);
        var a = notifyPeer(host);
        var b = notifyPeer(member);
        var c = notifyPeer(other);
        request(POST, path(id) + "/join", member, Map.of(), 0);
        for (var p : List.of(a, b)) assertEquals(id, p.notice("GATHERING_FULL").get("refId").asText());
        request(POST, path(id) + "/join", other, Map.of(), 40902);
        a.ping();
        b.ping();
        b.close();
        request(POST, path(id) + "/cancel", host, null, 0);
        a.notice("GATHERING_CANCELLED");
        c.ping();
        notifyPeer(member);
        var page = request(GET, NOTICES, member, null, 0);
        assertEquals(2, page.get("total").asInt());
        assertEquals("GATHERING_CANCELLED", page.at("/records/0/type").asText());
        assertEquals(0, request(GET, NOTICES, other, null, 0).get("total").asInt());
    }

    @Test void automaticCancellationNotifiesHostAndLocksConsultants() throws Exception {
        String host = student("HNU"), guest = student("CSU");
        String id = publish(host, 3, 2);
        var a = notifyPeer(host);
        var b = chat(id, guest);
        now = BASE.plus(Duration.ofHours(2));
        a.notice("GATHERING_CANCELLED");
        b.terminal("ROOM_LOCKED", "READONLY");
        a.ping();
        request(GET, history(id), guest, null, 40303);
        chat(id, host).readOnly();
    }

    @Test void fullLocksOnlyConsultantsAndQuitReopensUntilCancellation() throws Exception {
        String host = student("HNU"), member = student("CSU"), guest = student("HNU");
        String id = publish(host, 2, 2);
        var a = chat(id, host);
        var b = chat(id, member);
        var c = chat(id, guest);
        var first = b.text("可以参加吗", 3);
        assertEquals(first, a.next("MESSAGE").get("data"));
        assertEquals(first, c.next("MESSAGE").get("data"));
        for (var peer : List.of(a, b, c)) peer.ping();
        request(POST, path(id) + "/join", member, Map.of(), 0);
        c.terminal("ROOM_LOCKED", "FULL");
        connect("chat/" + id, guest, null, 403);
        request(GET, history(id), guest, null, 40303);
        a.next("SYSTEM");
        b.next("SYSTEM");
        b.text("已报名", 2);
        a.next("MESSAGE");
        request(POST, path(id) + "/quit", member, null, 0);
        a.next("SYSTEM");
        var reopened = chat(id, guest);
        assertEquals(2, request(GET, history(id), guest, null, 0).size());
        request(POST, path(id) + "/cancel", host, null, 0);
        reopened.terminal("ROOM_LOCKED", "READONLY");
        b.terminal("ROOM_LOCKED", "READONLY");
        a.next("SYSTEM");
        a.readOnly();
        assertEquals(2, request(GET, history(id), host, null, 0).size());
        assertEquals(1, request(GET, NOTICES, member, null, 0).get("total").asInt());
    }

    @Test void startLocksConsultantsAndExactlyOneDayAfterEndIsReadOnly() throws Exception {
        String host = student("HNU"), guest = student("CSU");
        String id = publish(host, 3, 2);
        request(POST, path(id) + "/join", student("HNU"), Map.of(), 0);
        var a = chat(id, host);
        var b = chat(id, guest);
        now = BASE.plus(Duration.ofHours(2));
        b.terminal("ROOM_LOCKED", "ONGOING");
        a.next("SYSTEM");
        request(GET, history(id), guest, null, 40303);
        connect("chat/" + id, guest, null, 403);
        now = BASE.plus(Duration.ofHours(28)).minusSeconds(1);
        String viewer = student("HNU");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertEquals(4, request(GET, path(id), viewer, null, 0).get("status").asInt()));
        a.text("留念", 1);
        now = now.plusSeconds(1);
        a.next("SYSTEM");
        a.readOnly();
    }

    private JsonNode upload(String user, byte[] bytes, int code) {
        // 默认流式连接在未登录上传返回 401 时无法读取响应体。
        http.getRestTemplate().setRequestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory(CLIENT));
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("file", new ByteArrayResource(bytes) {
            public String getFilename() { return "图片.jpg"; }
        });
        return request(POST, UPLOAD, user, form, code);
    }

    private byte[] image(String format) throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, bytes));
        return bytes.toByteArray();
    }

    @Test void uploadsValidateBytesSizeAndStudentPermission() throws Exception {
        String user = student("HNU");
        var png = image("png");
        upload(null, png, 40101);
        upload(login(ADMIN), png, 40303);
        upload(user, Arrays.copyOf(png, 12), 40001);
        upload(user, Arrays.copyOf(png, 5 * 1024 * 1024 + 1), 40001);
        for (String fmt : List.of("png", "jpg")) {
            String url = upload(user, image(fmt), 0).required("url").asText();
            assertTrue(java.nio.file.Files.isRegularFile(uploads.resolve(url.substring(9))));
            assertTrue(url.matches("/uploads/2030/01/[a-zA-Z0-9-]+\\." + fmt));
            var response = http.getForEntity(url, byte[].class);
            assertEquals(200, response.getStatusCode().value());
            assertNotNull(ImageIO.read(new java.io.ByteArrayInputStream(response.getBody())));
        }
        assertFalse(http.getForEntity("/uploads/2030/01/", String.class).getStatusCode().is2xxSuccessful());
    }

    @Test void validatesAndPersistsAllMessageKindsWithExclusiveCursor() throws Exception {
        String host = student("HNU");
        String id = publish(host, 3, 2);
        var a = chat(id, host);
        request(POST, "/api/admin/sensitive-words", login(ADMIN), Map.of("word", "禁用文本"), 0);
        a.send(Map.of("type", "TEXT", "content", "禁用文本", "clientMsgId", "1"));
        assertEquals(40002, a.next("ERROR").get("code").asInt());
        var poi = Map.of("poiId", "A1", "name", "南门", "address", "南门路", "lat", 28.18, "lng", 112.94);
        for (var bad : List.of(Map.of("type", "TEXT", "content", " "), Map.of("type", "TEXT", "content", "长".repeat(1001)),
                Map.of("type", "IMAGE", "content", "/uploads/2030/01/../bad.jpg"),
                Map.of("type", "IMAGE", "content", "/uploads/2030/01/" + UUID.randomUUID() + ".jpg"),
                Map.of("type", "IMAGE", "content", "https://example.org/1.png"),
                Map.of("type", "LOCATION", "content", "南门", "extra", Map.of("lat", 28)),
                Map.of("type", "LOCATION", "content", "南门", "extra", Map.of("poiId", "A1", "name", "南门", "address", "南门路", "lat", 91, "lng", 112.94)))) {
            var invalid = new HashMap<String, Object>(bad);
            invalid.put("clientMsgId", "1");
            a.send(invalid);
            assertEquals(40001, a.next("ERROR").get("code").asInt());
        }
        var first = a.text("集合", 1);
        assertEquals(1, first.required("msgType").asInt());
        String url = upload(host, image("png"), 0).required("url").asText();
        a.send(Map.of("type", "IMAGE", "content", url, "clientMsgId", "2"));
        var second = a.next("MESSAGE").required("data");
        assertEquals(2, second.get("msgType").asInt());
        assertEquals(url, second.get("content").asText());
        a.send(Map.of("type", "LOCATION", "content", "南门", "extra", poi, "clientMsgId", "3"));
        var third = a.next("MESSAGE").required("data");
        assertEquals(3, third.get("msgType").asInt());
        assertEquals(json.valueToTree(poi), third.get("extra"));
        var page = request(GET, history(id) + "?limit=2", host, null, 0);
        assertEquals(2, page.size());
        assertEquals(third.get("extra"), page.get(0).get("extra"));
        assertEquals(second.get("id"), page.get(1).get("id"));
        assertTrue(page.get(0).required("clientMsgId").isNull());
        var older = request(GET, history(id) + "?beforeId=" + second.get("id"), host, null, 0);
        assertEquals(1, older.size());
        assertEquals(first.get("id"), older.get(0).get("id"));
        request(GET, history(id) + "?limit=101", host, null, 40001);
        String other = publish(student("HNU"), 2, 2);
        assertEquals(0, request(GET, history(other), host, null, 0).size());
    }
}
