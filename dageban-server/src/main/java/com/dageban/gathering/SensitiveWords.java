package com.dageban.gathering;

import com.dageban.common.BusinessException;
import com.dageban.common.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.dageban.common.ErrorCode.*;

@Mapper
interface SensitiveWordMapper {
    record Word(long id, String word) {}

    @Select("SELECT id, word FROM sensitive_word WHERE level = 1 ORDER BY id DESC")
    List<Word> activeWords();

    @Insert("INSERT INTO sensitive_word (word, level) VALUES (#{word}, 1)")
    void add(String word);

    @Delete("DELETE FROM sensitive_word WHERE id = #{id}")
    int remove(long id);
}

@Service
public class SensitiveWords {
    private static class Node {
        final Map<Character, Node> children = new HashMap<>();
        boolean terminal;

        boolean contains(String text) {
            if (text == null) return false;
            for (int i = 0; i < text.length(); i++) {
                Node current = this;
                for (int j = i; j < text.length(); j++) {
                    current = current.children.get(text.charAt(j));
                    if (current == null) break;
                    if (current.terminal) return true;
                }
            }
            return false;
        }
    }

    private record Dictionary(Node root, List<SensitiveWordMapper.Word> words) {}
    private final SensitiveWordMapper mapper;
    private volatile Dictionary dictionary;

    SensitiveWords(SensitiveWordMapper mapper) { this.mapper = mapper; }

    // 同步重建后一次替换词表和树，读取线程始终使用同一份快照。
    private synchronized Dictionary load() {
        if (dictionary != null) return dictionary;
        var words = mapper.activeWords();
        Node root = new Node();
        for (var word : words) {
            Node current = root;
            for (char c : word.word().toCharArray()) current = current.children.computeIfAbsent(c, ignored -> new Node());
            current.terminal = true;
        }
        dictionary = new Dictionary(root, words);
        return dictionary;
    }

    synchronized SensitiveWordMapper.Word add(String raw) {
        String word = raw.strip();
        try {
            mapper.add(word);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(DUPLICATE);
        }
        dictionary = null;
        return load().words.stream().filter(w -> w.word().equals(word)).findFirst().orElseThrow();
    }

    synchronized void remove(long id) {
        if (mapper.remove(id) == 0) throw new BusinessException(NOT_FOUND);
        dictionary = null;
        load();
    }

    Page<SensitiveWordMapper.Word> words(int page, int size) {
        long offset = Page.offset(page, size);
        var words = load().words;
        return new Page<>(words.stream().skip(offset).limit(size).toList(), words.size(), page, size);
    }

    public boolean contains(String... texts) {
        Dictionary current = dictionary;
        Node root = (current == null ? load() : current).root;
        return java.util.Arrays.stream(texts).anyMatch(root::contains);
    }

    void requireClean(String... texts) {
        Dictionary current = dictionary;
        Node root = (current == null ? load() : current).root;
        for (String text : texts) if (root.contains(text)) throw new BusinessException(SENSITIVE_WORD);
    }
}
