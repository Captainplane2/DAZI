package com.dageban.gathering;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import com.dageban.common.Page;
import com.dageban.credit.Reputation;
import com.dageban.gathering.GatheringService.Filter;
import com.dageban.gathering.RecommendationMapper.*;
import org.apache.ibatis.session.SqlSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class RecommendationService {
    private final RecommendationMapper data;
    private final GatheringMapper gatherings;
    private final GatheringsEnricher enricher;
    private final Reputation reputation;
    private final Clock clock;
    private final SqlSession session;
    private final StringRedisTemplate redis;
    private final String chatPrefix;

    RecommendationService(RecommendationMapper data, GatheringMapper gatherings, GatheringsEnricher enricher,
                          Reputation reputation, Clock clock, SqlSession session, StringRedisTemplate redis,
                          @Value("${spring.datasource.url}") String url) {
        this.redis = redis;
        this.chatPrefix = "dageban:chat:" + UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)) + ":";
        this.data = data;
        this.gatherings = gatherings;
        this.enricher = enricher;
        this.reputation = reputation;
        this.clock = clock;
        this.session = session;
    }

    private record Profile(Map<String,Double> tags, Map<String,Double> categories, List<String> declared) {
        static Profile of(String json, List<History> history, LocalDateTime now) {
            var tags = new HashMap<String,Double>();
            var categories = new HashMap<String,Double>();
            for (var h : history) {
                double value = h.feedback() * Math.pow(0.5, Duration.between(h.ended(), now).toMinutes() / 43200.0);
                for (String tag : Tags.read(h.tags())) tags.merge(tag, value, Double::sum);
                categories.merge(h.category(), value, Double::sum);
            }
            tags.replaceAll((k,v) -> 0.45 * Math.tanh(v));
            categories.replaceAll((k,v) -> Math.tanh(v));
            var declared = Tags.read(json);
            for (String tag : declared) tags.merge(tag, 0.55, Double::sum);
            Tags.CATALOG.interests().forEach((category, values) -> {
                if (!Collections.disjoint(values, declared)) categories.merge(category, 0.55, Math::max);
            });
            return new Profile(tags, categories, declared);
        }
    }

    private static class Corpus {
        long count;
        final Map<String,Long> occurrences = new HashMap<>();
        void add(Collection<String> tags) {
            count++;
            for (String tag : tags) occurrences.merge(tag, 1L, Long::sum);
        }
        double dot(Map<String,Double> x, Map<String,Double> y) {
            double sum = 0;
            for (var e : x.entrySet()) {
                double idf = 1 + Math.log((count + 1.0) / (occurrences.getOrDefault(e.getKey(), 0L) + 1));
                sum += idf * idf * e.getValue() * y.getOrDefault(e.getKey(), 0.0);
            }
            return sum;
        }
        double cosine(Map<String,Double> x, Map<String,Double> y) {
            double norm = Math.sqrt(dot(x,x) * dot(y,y));
            return norm == 0 ? 0 : dot(x,y) / norm;
        }
    }

    private <T> void scan(LongFunction<List<T>> fetch, ToLongFunction<T> id, Consumer<List<T>> consume) {
        long after = 0;
        while (true) {
            var rows = fetch.apply(after);
            if (rows.isEmpty()) return;
            consume.accept(rows);
            after = id.applyAsLong(rows.get(rows.size()-1));
            // 只保留当前批次，避免同一事务的 MyBatis 一级缓存累积整张表。
            session.clearCache();
            if (rows.size() < 256) return;
        }
    }

    private record Ranked<T>(double score, long id, T value) {}

    // 固定大小的排序窗口，深页继续从上一个窗口的末位向后选，避免按用户传入的 offset 分配内存。
    private static <T> List<T> rank(long total, long offset, int size, Consumer<Consumer<Ranked<T>>> source) {
        if (offset >= total) return List.of();
        var order = Comparator.<Ranked<T>>comparingDouble(Ranked::score).reversed().thenComparingLong(Ranked::id);
        List<T> result = new ArrayList<>();
        Ranked<T> cursor = null;
        long position = 0;
        while (position < total && result.size() < size) {
            var best = new TreeSet<>(order);
            var previous = cursor;
            source.accept(item -> {
                if (previous == null || order.compare(item, previous) > 0) {
                    best.add(item);
                    if (best.size() > 1024) best.pollLast();
                }
            });
            if (best.isEmpty()) break;
            cursor = best.last();
            var window = new ArrayList<>(best);
            for (int i=0; i<window.size() && result.size()<size; i++) {
                if (i>0 && window.get(i-1).value() instanceof GatheringView prior) {
                    int pick = -1;
                    for (int j=i; j<Math.min(i+5,window.size()); j++) {
                        if (window.get(i).score()-window.get(j).score()>0.05) break;
                        var next = (GatheringView) window.get(j).value();
                        if (next.initiatorId != prior.initiatorId) {
                            if (pick < 0) pick = j;
                            if (!next.category.equals(prior.category)) { pick = j; break; }
                        }
                    }
                    if (pick > i) window.add(i,window.remove(pick));
                }
                if (position++ >= offset) result.add(window.get(i).value());
            }
        }
        return result;
    }

    private Profile viewer(Account a, LocalDateTime now) {
        return Profile.of(data.presets(a.id()), data.history(List.of(a.id()), a.id(), now), now);
    }

    public Page<GatheringView> recommend(Account account, Filter filter, int page, int size) {
        if (account.role()!=0) throw new BusinessException(ErrorCode.FORBIDDEN);
        long offset = Page.offset(page,size);
        int limit = account.creditScore()<60 ? 1 : account.verifyLevel()>=2 ? 5 : 2;
        // 与 ChatLimits 共用退局冷却；只读一次，不为每个候选执行报名锁定。
        String until = redis.opsForValue().get(chatPrefix + "{" + account.id() + "}:cooldown");
        if ((until != null && Long.parseLong(until)>clock.millis()) || data.frozen(account.id(),filter.now())
                || gatherings.activeParticipations(account.id())>=limit)
            return new Page<>(List.of(),0,page,size);
        var me = viewer(account,filter.now());
        var corpus = new Corpus();
        scan(after -> data.documents(account,filter,after), Document::id,
                rows -> rows.forEach(d -> corpus.add(Tags.read(d.tags()))));
        List<GatheringView> records = rank(corpus.count,offset,size, emit ->
                scan(after -> data.games(account,filter,after), (GatheringView g) -> g.id, rows -> {
                    var ratings = data.quality(rows.stream().map(g -> g.initiatorId).distinct().toList()).stream()
                            .collect(Collectors.toMap(Quality::host,Quality::rating));
                    var familiar = new HashSet<>(data.affinity(account,rows.stream().map(g -> g.id).toList()));
                    for (var g : rows) {
                        double score = scoreGame(g,me,corpus,filter.now(),ratings.getOrDefault(g.initiatorId,3.8/5),familiar.contains(g.id));
                        emit.accept(new Ranked<>(score,g.id,g));
                    }
                }));
        if (!records.isEmpty()) {
            var members = gatherings.members(records.stream().map(g -> g.id).toList(),null).stream()
                    .collect(Collectors.groupingBy(GatheringView.Member::gatheringId));
            var levels = levels(records.stream().collect(Collectors.toMap(g -> g.initiatorId,g -> g.initiatorScore,(x,y) -> x)),filter.now());
            for (var g : records) {
                g.members = members.getOrDefault(g.id,List.of());
                g.creditLevel = levels.get(g.initiatorId);
            }
            enricher.enrich(records);
        }
        return new Page<>(records,corpus.count,page,size);
    }

    private double scoreGame(GatheringView g, Profile me, Corpus corpus, LocalDateTime now, double rating, boolean familiar) {
        g.presetTags = Tags.read(g.presetTagsJson);
        var tags = new HashMap<String,Double>();
        g.presetTags.forEach(tag -> tags.put(tag,1.0));
        double similarity = corpus.cosine(me.tags,tags);
        double category = me.categories.getOrDefault(g.category,0.0);
        double quality = (g.initiatorScore/120.0 + rating)/2;
        double near = 1/(1+g.distanceMeters/2000.0);
        double soon = 1/(1+Duration.between(now,g.startTime).toMinutes()/1440.0);
        double proximity = 0.4*near + 0.3*soon + 0.3*Math.min(1,g.currentPeople/(double)g.minPeople);
        double score = me.tags.isEmpty() && me.categories.isEmpty()
                ? 0.5*quality + 0.5*proximity
                : 0.40*similarity + 0.18*category + 0.17*quality + (familiar ? 0.15 : 0) + 0.10*proximity;
        if (g.timeConflict) score *= 0.7;
        g.recommendScore = Math.round(score*100.0)/100.0;
        var reasons = new ArrayList<String>();
        if (similarity>0) g.presetTags.stream().filter(t -> me.tags.getOrDefault(t,0.0)>0).findFirst()
                .ifPresent(t -> reasons.add("符合你的兴趣：" + t));
        if (familiar) reasons.add("有熟悉的搭子参加");
        if (category>0) reasons.add("你偏好的" + g.category + "活动");
        if (g.initiatorScore>=75) reasons.add("发起人信誉良好");
        if (near>=0.5) reasons.add("距离较近");
        reasons.add(g.currentPeople>=g.minPeople ? "已达成局人数" : "还差" + (g.minPeople-g.currentPeople) + "人成局");
        g.recommendReasons = reasons.stream().limit(2).toList();
        return score;
    }

    record UserCard(long userId, String nickname, String avatar, String schoolCode, String creditLevel,
                    List<String> commonTags, List<String> recommendReasons, GatheringService.PublicCard gathering) {}
    private record Candidate(Person person, List<String> common, List<String> reasons) {}

    public Page<UserCard> users(Account a, int page, int size) {
        if (a.role()!=0) throw new BusinessException(ErrorCode.FORBIDDEN);
        long offset = Page.offset(page,size);
        var now = LocalDateTime.now(clock);
        var me = viewer(a,now);
        var corpus = new Corpus();
        profiles(a,now,(p,profile) -> corpus.add(profile.tags.keySet()));
        List<Candidate> selected = rank(corpus.count,offset,size, emit -> profiles(a,now,(p,profile) -> {
            var common = profile.declared.stream().filter(me.declared::contains).toList();
            double similarity = corpus.cosine(me.tags,profile.tags);
            boolean school = a.schoolCode().equals(p.school());
            double shared = me.categories.entrySet().stream().mapToDouble(e -> Math.min(e.getValue(),
                    profile.categories.getOrDefault(e.getKey(),0.0))).max().orElse(0);
            double quality = 0.8*p.score()/120.0 + 0.2*Math.tanh(p.praise()/3.0);
            double activity = (school ? 0.5 : 0) + (p.active() ? 0.5 : 0);
            double score = 0.45*similarity + 0.25*(p.positive() ? 1 : Math.max(0,shared)) + 0.15*quality + 0.15*activity;
            var reasons = new ArrayList<String>();
            if (!common.isEmpty()) reasons.add("共同兴趣：" + common.get(0));
            if (shared>0) reasons.add("喜欢相似的活动");
            if (school) reasons.add("同校同学");
            if (p.active()) reasons.add("近期活跃");
            reasons.add(p.score()>=75 ? "信誉良好" : "三校搭子");
            emit.accept(new Ranked<>(score,p.id(),new Candidate(p,common,reasons.stream().limit(2).toList())));
        }));
        if (selected.isEmpty()) return new Page<>(List.of(),corpus.count,page,size);
        var levels = levels(selected.stream().collect(Collectors.toMap(c -> c.person.id(),c -> c.person.score())),now);
        var filter = new Filter(null,a.schoolCode(),2,null,null,false,now);
        var cards = data.cards(a,filter,selected.stream().map(c -> c.person.id()).toList()).stream()
                .collect(Collectors.toMap(Card::userId,c -> new GatheringService.PublicCard(c.id(),c.title(),c.category(),
                        c.startTime(),c.endTime(),c.status(),c.currentPeople(),c.maxPeople())));
        var records = selected.stream().map(c -> {
            var p = c.person;
            return new UserCard(p.id(),p.nickname(),p.avatar(),p.school(),levels.get(p.id()),c.common,c.reasons,cards.get(p.id()));
        }).toList();
        return new Page<>(records,corpus.count,page,size);
    }

    private void profiles(Account a, LocalDateTime now, java.util.function.BiConsumer<Person,Profile> consume) {
        scan(after -> data.people(a,now,after),Person::id, people -> {
            var histories = data.history(people.stream().map(Person::id).toList(),a.id(),now).stream()
                    .collect(Collectors.groupingBy(History::userId));
            people.forEach(p -> consume.accept(p,Profile.of(p.tags(),histories.getOrDefault(p.id(),List.of()),now)));
        });
    }

    private Map<Long,String> levels(Map<Long,Integer> scores, LocalDateTime now) {
        var result = new HashMap<Long,String>();
        var high = new ArrayList<Long>();
        scores.forEach((id,score) -> {
            if (score<100) result.put(id,reputation.level(id,score));
            else high.add(id);
        });
        // 高分档需要读取履约记录，按页一次聚合，不逐人查账本。
        if (!high.isEmpty()) {
            high.forEach(id -> result.put(id,"GOOD"));
            for (var log : data.trackRecords(high,now)) {
                if (log.fresh()) result.put(log.id(),scores.get(log.id())>=110 && log.completed()>=15 && !log.penalty()
                        ? "LONG_TERM_EXCELLENT" : "EXCELLENT");
            }
        }
        return result;
    }
}
