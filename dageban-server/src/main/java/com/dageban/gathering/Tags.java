package com.dageban.gathering;

import com.dageban.common.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.*;
import static com.dageban.common.ErrorCode.*;

@Component
public class Tags {
    record Catalog(Map<String,List<String>> interests, List<String> habits, List<String> reviewTags,
                   List<String> feedbackTags, int maxPreset, int maxCustom, int maxCustomLength) {}

    public static final Catalog CATALOG = new Catalog(Map.of(
            "约饭", List.of("火锅", "烧烤", "咖啡", "奶茶", "探店", "食堂", "甜品", "夜宵"),
            "自习", List.of("考研", "考公", "图书馆", "英语", "四六级", "编程", "阅读", "期末复习"),
            "运动", List.of("羽毛球", "篮球", "乒乓球", "足球", "排球", "跑步", "健身", "游泳", "骑行", "网球"),
            "桌游", List.of("狼人杀", "剧本杀", "密室逃脱", "卡牌", "棋类", "桌游"),
            "出游", List.of("徒步", "爬山", "露营", "摄影", "看展", "逛街", "城市漫步"),
            "其他", List.of("音乐", "电影", "动漫", "游戏", "唱歌", "志愿服务")),
            List.of("早起", "夜猫子", "周末", "工作日", "安静", "慢热", "社恐友好", "新手友好", "轻松休闲", "竞技", "准时", "AA制", "不喝酒", "不抽烟"),
            List.of("准时", "好相处", "靠谱", "氛围好", "沟通顺畅", "热心组织", "迟到", "临时变动多", "沟通不顺畅"),
            List.of("组织给力", "氛围超棒", "物超所值", "节奏舒适", "略显冷场", "与描述有出入"), 7, 2, 12);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final SensitiveWords words;

    public Tags(SensitiveWords words) { this.words = words; }

    public String presets(List<String> tags) {
        return encode(tags, CATALOG.maxPreset(), true);
    }

    public String custom(List<String> tags) {
        return encode(tags, CATALOG.maxCustom(), false);
    }

    private String encode(List<String> tags, int max, boolean preset) {
        if (tags == null) return null;
        if (tags.size() > max) throw new BusinessException(VALIDATION);
        var result = new LinkedHashSet<String>();
        for (String raw : tags) {
            if (raw == null || raw.isBlank()) throw new BusinessException(VALIDATION);
            String tag = raw.strip();
            if (preset) {
                if (!CATALOG.habits().contains(tag) && CATALOG.interests().values().stream().noneMatch(list -> list.contains(tag)))
                    throw new BusinessException(VALIDATION);
            } else {
                if (tag.codePointCount(0, tag.length()) > CATALOG.maxCustomLength()) throw new BusinessException(VALIDATION);
                if (words.contains(tag)) throw new BusinessException(SENSITIVE_WORD);
            }
            result.add(tag);
        }
        return JSON.valueToTree(result).toString();
    }

    public static List<String> read(String json) {
        if (json == null) return List.of();
        try { return JSON.readValue(json, new TypeReference<List<String>>() {}); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
