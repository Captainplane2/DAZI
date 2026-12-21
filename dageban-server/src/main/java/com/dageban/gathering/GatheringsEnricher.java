package com.dageban.gathering;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class GatheringsEnricher {
    private final JdbcTemplate db;

    public GatheringsEnricher(JdbcTemplate db) {
        this.db = db;
    }

    public void enrich(List<GatheringView> records) {
        if (records.isEmpty()) return;
        String placeholders = String.join(",", java.util.Collections.nCopies(records.size(), "?"));
        List<TagRow> rows = db.query(
                "SELECT id,preset_tags_json,custom_tags_json FROM gathering WHERE id IN (" + placeholders + ")",
                (rs, n) -> new TagRow(rs.getLong(1), rs.getString(2), rs.getString(3)),
                records.stream().map(view -> view.id).toArray());
        Map<Long, TagRow> byId = rows.stream().collect(Collectors.toMap(TagRow::id, Function.identity()));
        for (GatheringView view : records) {
            TagRow row = byId.get(view.id);
            if (row == null) continue;
            view.presetTags = Tags.read(row.presets());
            view.customTags = Tags.read(row.custom());
        }
    }

    private record TagRow(long id, String presets, String custom) {}
}
