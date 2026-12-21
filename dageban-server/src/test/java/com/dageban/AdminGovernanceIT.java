package com.dageban;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.dageban.FriendPostIT.*;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gathering.scan-delay-ms=30", "spring.datasource.url=${IT_DB_URL:jdbc:mysql://127.0.0.1:13306/dageban?serverTimezone=Asia/Shanghai}",
        "spring.datasource.username=${IT_DB_USERNAME:root}", "spring.datasource.password=${IT_DB_PASSWORD:}",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.port=${IT_REDIS_PORT:16379}"})
@Import(FriendPostIT.Seams.class)
@DirtiesContext
class AdminGovernanceIT {
    static final String USERS = "/api/admin/users", POSTS = "/api/admin/posts/", WORDS = "/api/admin/sensitive-words";
    final FriendPostIT api = new FriendPostIT();
    String admin;

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) { FriendPostIT.config(registry); }

    @BeforeEach void setup(@LocalServerPort int port, @Autowired TestRestTemplate http,
                           @Autowired ObjectMapper json, @Autowired Clock clock) {
        api.port = port;
        api.http = http;
        api.json = json;
        api.clock = clock;
        admin = api.login(ADMIN);
    }

    @Test void studentsOnlyAndCombinedFilters() {
        long before = api.get(USERS,admin).required("total").asLong();
        String a = api.student("HNU",false), b = api.student("HNU",true), c = api.student("CSU",false);
        api.call(GET,USERS,a,null,40303);
        api.call(GET,USERS + "?status=3",admin,null,40001);
        api.call(GET,USERS + "?page=0",admin,null,40001);
        var all = api.get(USERS,admin);
        assertEquals(before + 3,all.required("total").asLong());
        assertEquals(api.id(c),all.at("/records/0/id").asLong());
        var keys = new HashSet<String>();
        all.at("/records/0").fieldNames().forEachRemaining(keys::add);
        assertEquals(Set.of("id","nickname","avatar","schoolCode","verifyLevel","creditScore","status","creditLevel","freezeCount"),keys);
        for (var row : all.required("records")) assertNotEquals(api.id(admin),row.required("id").asLong());
        String filter = USERS + "?schoolCode=HNU&status=1&size=1";
        var page = api.get(filter,admin);
        assertEquals(api.id(b),page.at("/records/0/id").asLong());
        assertEquals(api.id(a),api.get(filter + "&page=2",admin).at("/records/0/id").asLong());
        long uid = api.id(b);
        api.call(PUT,USERS + "/" + uid + "/status",admin,Map.of("status",2),0);
        assertEquals(page.required("total").asLong()-1,api.get(filter,admin).required("total").asLong());
        assertEquals(uid,api.get(USERS + "?schoolCode=HNU&status=2",admin).at("/records/0/id").asLong());
        api.call(PUT,USERS + "/" + uid + "/status",admin,Map.of("status",1),0);
    }

    private com.fasterxml.jackson.databind.JsonNode control(FriendPostIT.Peer peer, String type) throws Exception {
        String raw = peer.inbox.poll(5,TimeUnit.SECONDS);
        assertNotNull(raw);
        var frame = api.json.readTree(raw);
        assertEquals(type, frame.required("type").asText());
        return frame;
    }

    @Test void banDisconnectsBothChannelsAndUnbanRestoresAccess() throws Exception {
        String a = api.student("HNU",true);
        long uid = api.id(a), g = api.gather(a,2,4,0);
        String path = USERS + "/" + uid + "/status";
        try (var notify = api.new Peer(a,"notify"); var chat = api.new Peer(a,"chat/" + g)) {
            api.call(PUT,path,admin,Map.of("status",2),0);
            for (var peer : List.of(notify,chat)) {
                assertEquals("BANNED",control(peer,"KICKED").required("reason").asText());
                await().until(peer.ws::isInputClosed);
            }
            api.call(GET,"/api/user/profile",a,null,40301);
            api.call(PUT,path,admin,Map.of("status",1),0);
            assertEquals(uid,api.id(a));
        }
        try (var notify = api.new Peer(a,"notify"); var chat = api.new Peer(a,"chat/" + g)) {
            assertFalse(notify.ws.isInputClosed() || chat.ws.isInputClosed());
        }
    }

    @Test void takedownAndAuthorRace() throws Exception {
        String a = api.student("HNU",true), b = api.student("CSU",false);
        long g = api.gather(a,2,4,0);
        var body = Map.of("content","周末活动","gatheringId",g);
        long pid = api.post(P,a,body);
        long report = api.post("/api/reports",b,Map.of("targetType",3,"targetId",pid,"reason","请核查"));
        var profile = api.get("/api/user/profile",a);
        int count = api.get(N,a).required("total").asInt();
        api.call(DELETE,POSTS + pid,b,null,40303);
        api.call(DELETE,POSTS + Long.MAX_VALUE,admin,null,40401);
        try (var peer = api.new Peer(a,"notify")) {
            api.race(() -> api.request(DELETE,POSTS + pid,admin,null),
                    () -> api.request(DELETE,POSTS + pid,admin,null),40902);
            peer.notice(a,"POST_REMOVED",pid);
            api.call(GET,P + "/" + pid,admin,null,40401);
            api.call(DELETE,P + "/" + pid,a,null,40902);
            assertEquals(0,api.get(P + "?gatheringId=" + g,b).required("total").asInt());
            assertEquals(profile,api.get("/api/user/profile",a));
            assertTrue(api.get("/api/admin/reports?status=0",admin).findValuesAsText("id").contains(Long.toString(report)));
            long deleted = api.post(P,a,body);
            api.call(DELETE,P + "/" + deleted,a,null,0);
            api.call(DELETE,POSTS + deleted,admin,null,40902);
            long contested = api.post(P,a,body);
            var won = new AtomicBoolean();
            api.race(() -> {
                var response = api.request(DELETE,POSTS + contested,admin,null);
                won.set(response.required("code").asInt()==0);
                return response;
            }, () -> api.request(DELETE,P + "/" + contested,a,null),40902);
            if (won.get()) peer.notice(a,"POST_REMOVED",contested);
            assertNull(peer.inbox.poll(300,TimeUnit.MILLISECONDS));
            assertEquals(count + (won.get()?2:1),api.get(N,a).required("total").asInt());
            api.call(GET,P + "/" + contested,b,null,40401);
        }
        dismiss(report);
    }

    void dismiss(long report) {
        api.call(PUT,"/api/admin/reports/" + report + "/handle",admin,Map.of("status",2,"adminRemark","核查完毕"),0);
    }

    @Test void liveDictionaryAcrossWrites() throws Exception {
        String a = api.student("HNU",true), b = api.student("CSU",false);
        long done = api.shared(a,b);
        api.advance(240,done,a,4);
        long room = api.shared(a,b);
        long pid = api.post(P,a,Map.of("content","活动记录"));
        String word = "热词" + UUID.randomUUID().toString().substring(0,6);
        var review = Map.of("gatheringId",done,"toUserId",api.id(b),"rating",1,"comment",word);
        var report = Map.of("targetType",3,"targetId",pid,"reason",word);
        var start = LocalDateTime.now(api.clock).plusHours(6);
        var draft = new HashMap<String,Object>(Map.of("category","运动","locationName","南门","maxPeople",4,
                "startTime",start.toString(),"endTime",start.plusHours(1).toString(),"schoolScope",2));
        long wid = api.post(WORDS,admin,Map.of("word",word));
        api.call(POST,WORDS,admin,Map.of("word",word),40904);
        try (var chat = api.new Peer(b,"chat/" + room)) {
            for (int code : List.of(40002,0)) {
                if (code==0) api.call(DELETE,WORDS + "/" + wid,admin,null,0);
                assertEquals(code!=0,api.get(WORDS,admin).findValuesAsText("word").contains(word));
                draft.put("title",word);
                draft.remove("description");
                api.call(POST,"/api/gatherings",a,draft,code);
                draft.put("title","健身");
                draft.put("description",word);
                api.call(POST,"/api/gatherings",a,draft,code);
                chat.send(Map.of("type","TEXT","content",word,"clientMsgId","msg" + code));
                if (code==0) assertEquals(word,chat.next("MESSAGE").required("content").asText());
                else assertEquals(code,control(chat,"ERROR").required("code").asInt());
                api.call(POST,"/api/reviews",a,review,code);
                api.call(PUT,"/api/user/profile",a,Map.of("nickname","同学","customTags",List.of(word)),code);
                api.call(POST,"/api/gatherings/" + done + "/feedback",b,Map.of("overallScore",4,"comment",word),code);
                api.call(POST,P,a,Map.of("content",word),code);
                var result = api.call(POST,"/api/reports",b,report,code);
                if (code==0) dismiss(result.required("id").asLong());
            }
        }
    }
}
