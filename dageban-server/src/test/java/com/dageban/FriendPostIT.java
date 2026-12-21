package com.dageban;

import com.dageban.seam.ReportVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.test.annotation.DirtiesContext;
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
@DirtiesContext
class FriendPostIT {
    static final String F = "/api/friends", APPLY = F + "/apply", INVITE = F + "/invite", INBOX = F + "?status=0";
    static final String P = "/api/posts", G = "/api/gatherings/", N = "/api/notifications";
    static final String ADMIN = UUID.randomUUID() + "@example.org", PASSWORD = UUID.randomUUID().toString();
    static final Map<String,String> MAIL = new ConcurrentHashMap<>();
    static volatile Instant now = Instant.parse("2035-01-01T00:00:00Z");
    @LocalServerPort int port;
    @Autowired TestRestTemplate http;
    @Autowired ObjectMapper json;
    @Autowired Clock clock;

    @DynamicPropertySource static void config(DynamicPropertyRegistry r) {
        String key = UUID.randomUUID().toString();
        r.add("JWT_SECRET", () -> key);
        r.add("ADMIN_EMAIL", () -> ADMIN);
        r.add("ADMIN_PASSWORD", () -> PASSWORD);
    }

    @TestConfiguration static class Seams {
        @Bean @Primary Clock testClock() {
            return new Clock() {
                public Instant instant() { return now; }
                public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
                public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
            };
        }
        @Bean @Primary com.dageban.seam.EmailSender mailbox() { return (email, subject, text) -> MAIL.put(email, text); }
        @Bean @Primary ReportVerifier manual() {
            return code -> new ReportVerifier.VerificationResult(false, null, null, null, true, "转人工");
        }
    }

    JsonNode request(HttpMethod method, String path, String token, Object body) {
        var headers = new HttpHeaders();
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        JsonNode result = response.getBody();
        assertNotNull(result, path);
        int code = result.required("code").asInt();
        assertEquals(code == 0 ? 200 : code / 100, response.getStatusCode().value(), path);
        return result;
    }
    JsonNode call(HttpMethod method, String path, String token, Object body, int code) {
        var result = request(method, path, token, body);
        assertEquals(code, result.required("code").asInt(), path + result.path("message"));
        return result.required("data");
    }
    JsonNode get(String path, String token) { return call(GET, path, token, null, 0); }
    long post(String path, String token, Object body) { return call(POST,path,token,body,0).required("id").asLong(); }
    String login(String email) {
        return call(POST,"/api/auth/login",null,Map.of("email",email,"password",PASSWORD),0).required("token").asText();
    }
    String student(String school, boolean verified) {
        String email = UUID.randomUUID() + "@" + school.toLowerCase(Locale.ROOT) + ".edu.cn";
        call(POST,"/api/auth/email-code",null,Map.of("email",email,"schoolCode",school),0);
        var code = Pattern.compile("\\b[0-9]{6}\\b").matcher(MAIL.remove(email));
        assertTrue(code.find());
        call(POST,"/api/auth/register",null,Map.of("email",email,"schoolCode",school,"code",code.group(),"password",PASSWORD),0);
        String token = login(email);
        if (verified) {
            long submission = post("/api/verify/chsi",token,Map.of("consent",true,"code",UUID.randomUUID().toString().replace("-","").substring(0,12)));
            call(POST,"/api/admin/verifies/" + submission + "/approve",login(ADMIN),Map.of("gender",1),0);
        }
        return token;
    }
    long id(String token) { return get("/api/user/profile",token).required("id").asLong(); }
    long gather(String host, int scope, int max, int gender) {
        var start = LocalDateTime.now(clock).plusHours(3);
        return post("/api/gatherings",host,Map.of("category","运动","title","晨跑","locationName","南门","schoolScope",scope,
                "startTime",start.toString(),"endTime",start.plusHours(1).toString(),"maxPeople",max,"genderLimit",gender));
    }
    void advance(long minutes, long g, String host, int status) {
        now = now.plus(Duration.ofMinutes(minutes));
        await().untilAsserted(() -> assertEquals(status,get(G + g,host).required("status").asInt()));
    }
    long shared(String a, String b) {
        long g = gather(a,2,4,0);
        call(POST,G + g + "/join",b,Map.of(),0);
        return g;
    }
    Map<String,Long> apply(String b,long g) { return Map.of("friendId",id(b),"sourceGatheringId",g); }
    Map<String,Long> invite(String b,long g) { return Map.of("friendId",id(b),"gatheringId",g); }
    String handle(long id) { return F + "/" + id + "/handle"; }
    long relation(String a,String b) {
        var page = get(F,a);
        assertEquals(1,page.required("total").asInt());
        assertEquals(id(b),page.at("/records/0/friendId").asLong());
        return page.at("/records/0/id").asLong();
    }
    void race(Callable<JsonNode> first, Callable<JsonNode> second, int loser) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var jobs = List.of(first,second).stream().map(op -> pool.submit(() -> {
                barrier.await(5,TimeUnit.SECONDS);
                return op.call().required("code").asInt();
            })).toList();
            var codes = new ArrayList<Integer>();
            for (var job : jobs) codes.add(job.get(10,TimeUnit.SECONDS));
            assertEquals(List.of(0,loser),codes.stream().sorted().toList());
        } finally { pool.shutdownNow(); }
    }

    @Test void concurrentDirectionsAcceptanceDeletionAndReplay() throws Exception {
        String a = student("HNU",true), b = student("HNU",true);
        long g = shared(a,b);
        advance(240,g,a,4);
        var ab = apply(b,g);
        var ba = apply(a,g);
        race(() -> request(POST,APPLY,a,ab), () -> request(POST,APPLY,b,ba),40904);
        call(POST,APPLY,a,ab,40904);
        call(POST,APPLY,b,ba,40904);
        String receiver = get(INBOX,a).path("total").asInt() == 1 ? a : b;
        String sender = receiver.equals(a) ? b : a;
        assertEquals(0,get(INBOX,sender).path("total").asInt());
        var row = get(INBOX,receiver).at("/records/0");
        assertEquals(id(sender),row.path("friendId").asLong());
        assertEquals(g,row.path("sourceGatheringId").asLong());
        long pending = row.required("id").asLong();
        call(DELETE,F + "/" + pending,sender,null,40902);
        call(PUT,handle(pending),sender,Map.of("status",1),40303);
        call(PUT,handle(pending),receiver,Map.of("status",2),0);
        call(DELETE,F + "/" + pending,sender,null,40902);
        call(PUT,handle(pending),receiver,Map.of("status",1),40902);
        long next = post(APPLY,a,ab);
        assertNotEquals(pending,next);
        call(PUT,handle(pending),receiver,Map.of("status",1),40401);
        Callable<JsonNode> accept = () -> request(PUT,handle(next),b,Map.of("status",1));
        race(accept,accept,40902);
        call(POST,APPLY,a,ab,40904);
        long left = relation(a,b), right = relation(b,a);
        assertEquals(next,left);
        assertNotEquals(left,right);
        call(DELETE,F + "/" + left,b,null,40303);
        race(() -> request(DELETE,F + "/" + left,a,null), () -> request(DELETE,F + "/" + right,b,null),40401);
        long fresh = post(APPLY,a,ab);
        call(PUT,handle(fresh),b,Map.of("status",1),0);
        call(DELETE,F + "/" + left,a,null,40401);
        call(DELETE,F + "/" + right,b,null,40401);
        assertEquals(fresh,relation(a,b));
        assertNotEquals(right,relation(b,a));
        call(GET,F + "?size=51",a,null,40001);
        call(GET,F + "?status=2",a,null,40001);
    }

    @Test void recentCardsRespectSchoolScope() {
        String a = student("HNU",true), b = student("HNU",false), outsider = student("CSU",false);
        long g = gather(a,1,4,0);
        call(POST,G + g + "/join",b,Map.of(),0);
        advance(240,g,a,4);
        String card = "/api/users/" + id(a);
        assertEquals(g,get(card,b).at("/recentGatherings/0/id").asLong());
        assertTrue(get(card,outsider).required("recentGatherings").isEmpty());
    }

    @Test void attendanceAndRestorationBeforeSettlement() {
        String a = student("HNU",true), b = student("HNU",false), outsider = student("HNU",false), admin = login(ADMIN);
        long g = shared(a,b);
        var body = apply(b,g);
        call(POST,APPLY,b,apply(a,g),40302);
        call(POST,INVITE,b,invite(a,g),40302);
        call(POST,APPLY,a,body,40303);
        advance(181,g,a,3);
        call(PUT,G + g + "/attendance",a,Map.of("items",List.of(Map.of("userId",id(b),"attendanceStatus",2))),0);
        advance(59,g,a,4);
        assertTrue(get("/api/users/" + id(b),a).required("recentGatherings").isEmpty());
        call(POST,G + g + "/feedback",b,Map.of("overallScore",3),40303);
        call(POST,APPLY,a,body,40303);
        call(POST,APPLY,a,apply(outsider,g),40303);
        call(POST,APPLY,a,apply(a,g),40001);
        long report = post("/api/reports",b,Map.of("targetType",2,"targetId",id(a),"gatheringId",g,"reason","误标申诉"));
        call(PUT,"/api/admin/reports/" + report + "/handle",admin,Map.of("status",1,"adminRemark","已核查","wrongNoShow",true),0);
        assertEquals(g,get("/api/users/" + id(b),a).at("/recentGatherings/0/id").asLong());
        assertEquals(80,get("/api/user/profile",b).required("creditScore").asInt());
        String status = "/api/admin/users/" + id(b) + "/status";
        call(PUT,status,admin,Map.of("status",2),0);
        call(POST,APPLY,a,body,40303);
        call(PUT,status,admin,Map.of("status",1),0);
        post(APPLY,a,body);
    }

    class Peer implements WebSocket.Listener, AutoCloseable {
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        final StringBuilder parts = new StringBuilder();
        final WebSocket ws;
        Peer(String token,String channel) throws Exception {
            ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(
                    URI.create("ws://127.0.0.1:" + port + "/ws/" + channel + "?token=" + token),this).get(5,TimeUnit.SECONDS);
            send(Map.of("type","PING"));
            next("PONG");
        }
        public CompletionStage<?> onText(WebSocket socket,CharSequence text,boolean last) {
            parts.append(text);
            if (last) { inbox.add(parts.toString()); parts.setLength(0); }
            socket.request(1);
            return null;
        }
        void send(Object frame) throws Exception { ws.sendText(json.writeValueAsString(frame),true).get(3,TimeUnit.SECONDS); }
        JsonNode next(String type) throws Exception {
            String text = inbox.poll(5,TimeUnit.SECONDS);
            assertNotNull(text);
            var frame = json.readTree(text);
            assertEquals(type,frame.path("type").asText());
            return frame.path("data");
        }
        void notice(String token,String type,long ref) throws Exception {
            var frame = next("NOTIFY");
            var row = get(N,token).at("/records/0");
            assertEquals(type,frame.path("notifyType").asText());
            assertEquals(type,row.path("type").asText());
            assertEquals(ref,frame.path("refId").asLong());
            for (String key : List.of("id","refId")) assertEquals(row.required(key),frame.required(key));
        }
        public void close() { ws.abort(); }
    }

    @Test void noticesSilentRemovalAndOldRoom() throws Exception {
        String a = student("HNU",true), b = student("CSU",false);
        long source = shared(a,b);
        advance(240,source,a,4);
        long room = shared(a,b), open = gather(a,2,4,0), local = gather(a,1,4,0);
        var invitation = invite(b,open);
        try (var owner = new Peer(a,"notify"); var guest = new Peer(b,"notify"); var chat = new Peer(b,"chat/" + room)) {
            long request = post(APPLY,a,apply(b,source));
            guest.notice(b,"FRIEND_REQUEST",request);
            call(PUT,handle(request),b,Map.of("status",1),0);
            call(POST,INVITE,a,invite(b,local),40303);
            call(POST,INVITE,a,invite(b,room),40904);
            call(POST,INVITE,a,invitation,0);
            guest.notice(b,"FRIEND_INVITE",open);
            assertEquals(1,get(G + open,b).required("currentPeople").asInt());
            var oldA = get(N,a);
            var oldB = get(N,b);
            assertTrue(call(DELETE,F + "/" + relation(b,a),b,null,0).isNull());
            var stale = request(POST,INVITE,a,invitation);
            assertEquals(40303,stale.required("code").asInt());
            assertEquals("已不是好友，请重新添加好友",stale.required("message").asText());
            for (String token : List.of(a,b)) {
                assertEquals(0,get(F,token).required("total").asInt());
                assertEquals(0,get(INBOX,token).required("total").asInt());
            }
            assertNull(guest.inbox.poll(300,TimeUnit.MILLISECONDS));
            assertNull(owner.inbox.poll(300,TimeUnit.MILLISECONDS));
            assertEquals(oldA,get(N,a));
            assertEquals(oldB,get(N,b));
            chat.send(Map.of("type","TEXT","content","集合","clientMsgId","1"));
            assertEquals("集合",chat.next("MESSAGE").path("content").asText());
            assertEquals(open,get(G + open,b).path("id").asLong());
            call(POST,G + open + "/join",b,Map.of(),40901);
            call(POST,G + open + "/join",b,Map.of("force",true),0);
        }
    }

    @Test void inviteRequiresOwnerGenderAndOpenSeats() {
        String a = student("HNU",true), b = student("HNU",false);
        long source = shared(a,b);
        advance(240,source,a,4);
        call(PUT,handle(post(APPLY,a,apply(b,source))),b,Map.of("status",1),0);
        call(POST,INVITE,a,invite(b,gather(a,2,4,1)),40303);
        call(POST,INVITE,a,invite(b,gather(b,2,4,0)),40303);
        long full = gather(a,2,2,0);
        call(POST,G + full + "/join",student("HNU",false),Map.of(),0);
        call(POST,INVITE,a,invite(b,full),40902);
        call(POST,INVITE,a,invite(b,source),40902);
    }

    @Test void postsValidationReportAndAuthorRemoval() {
        String a = student("HNU",true), b = student("CSU",false), admin = login(ADMIN);
        var plain = Map.of("content","正文");
        call(GET,P,null,null,40101);
        call(POST,P,b,plain,40302);
        call(POST,P,admin,plain,40303);
        call(POST,P,a,Map.of("content","  "),40001);
        call(POST,P,a,Map.of("content","字".repeat(501)),40001);
        call(POST,"/api/admin/sensitive-words",admin,Map.of("word","禁用动态"),0);
        call(POST,P,a,Map.of("content","禁用动态"),40002);
        String img = "/uploads/2035/01/" + UUID.randomUUID() + ".jpg";
        call(POST,P,a,Map.of("content","图","images",Collections.nCopies(5,img)),40001);
        call(POST,P,a,Map.of("content","图","images",List.of("https://example.org/test.jpg")),40001);
        long g = gather(a,2,4,0);
        var body = Map.of("content","  正文  ","images",List.of(img),"gatheringId",g);
        call(POST,P,student("HNU",true),body,40303);
        long pid = post(P,a,body);
        String detail = P + "/" + pid, query = P + "?gatheringId=" + g;
        call(GET,detail,null,null,40101);
        var item = get(detail,admin);
        assertEquals("正文",item.required("content").asText());
        assertEquals(img,item.at("/images/0").asText());
        assertEquals(0,get(query + "&schoolCode=CSU",b).required("total").asInt());
        assertEquals(pid,get(query + "&schoolCode=HNU",b).at("/records/0/id").asLong());
        long report = post("/api/reports",b,Map.of("targetType",3,"targetId",pid,"reason","动态举报"));
        call(DELETE,detail,b,null,40303);
        call(DELETE,detail,admin,null,40303);
        call(DELETE,detail,a,null,0);
        call(GET,detail,admin,null,40401);
        assertEquals(0,get(query,b).required("total").asInt());
        assertEquals(g,get(G + g,a).path("id").asLong());
        assertTrue(get("/api/admin/reports?status=0",admin).findValuesAsText("id").contains(Long.toString(report)));
        call(PUT,"/api/admin/reports/" + report + "/handle",admin,Map.of("status",2,"adminRemark","核查结束"),0);
        assertTrue(get("/api/admin/reports?status=2",admin).findValuesAsText("id").contains(Long.toString(report)));
        post(P,a,plain);
    }

    @Test void privateCardAndLiveSeats() {
        String a = student("HNU",true), b = student("HNU",false), other = student("CSU",false);
        long g = gather(a,1,2,0);
        var body = Map.of("content","一起去","gatheringId",g);
        long first = post(P,a,body), second = post(P,a,body);
        String detail = P + "/" + second, query = P + "?gatheringId=" + g;
        assertEquals(first,get(query + "&page=2&size=1",b).at("/records/0/id").asLong());
        var hidden = get(detail,other);
        assertTrue(hidden.path("gathering").isNull());
        assertFalse(hidden.has("gatheringId"));
        assertEquals(hidden,get(P,other).at("/records/0"));
        assertEquals(0,get(query,other).required("total").asInt());
        var card = get(detail,b).required("gathering");
        assertEquals(1,card.required("remainingSeats").asInt());
        assertTrue(card.required("canJoin").asBoolean());
        for (String key : List.of("lat","lng","members","address","locationName")) assertFalse(card.has(key));
        call(POST,G + g + "/join",b,Map.of(),0);
        var full = get(query,b).at("/records/0/gathering");
        assertEquals(0,full.required("remainingSeats").asInt());
        assertFalse(full.required("canJoin").asBoolean());
        call(POST,P,a,body,40902);
        call(POST,G + g + "/quit",b,null,0);
        assertEquals(card,get(detail,b).required("gathering"));
        call(POST,G + g + "/cancel",a,null,0);
        assertFalse(get(detail,b).at("/gathering/canJoin").asBoolean(true));
        call(POST,P,a,body,40902);
        long next = shared(a,b);
        String path = P + "/" + post(P,a,Map.of("content","下一场","gatheringId",next));
        advance(180,next,a,3);
        assertFalse(get(path,other).at("/gathering/canJoin").asBoolean(true));
        advance(60,next,a,4);
        assertFalse(get(path,other).at("/gathering/canJoin").asBoolean(true));
    }
}
