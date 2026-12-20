package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.BusinessException;
import com.dageban.common.Page;
import com.dageban.gathering.SensitiveWords;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import static com.dageban.common.ErrorCode.*;

@Service
class PostService {
    record Card(long id, String title, String category, LocalDateTime startTime, LocalDateTime endTime,
                int status, int currentPeople, int maxPeople, int remainingSeats, boolean canJoin) {}
    record View(long id, long authorId, String nickname, String avatar, String schoolCode, String content,
                List<String> images, LocalDateTime createdAt, Card gathering) {}

    private final PostMapper posts;
    private final FriendMapper friends;
    private final SensitiveWords words;
    private final ObjectMapper json;
    private final Clock clock;

    private final com.dageban.verify.Notifications notices;

    @Transactional
    public void takeDown(long id) {
        var state = posts.lock(id);
        if (state == null) throw new BusinessException(NOT_FOUND);
        if (state.status() != 1 || posts.takeDown(id) != 1) throw new BusinessException(INVALID_STATE);
        notices.send(state.authorId(), "POST_REMOVED", "动态已下架", "管理员已下架你的动态", id);
    }

    PostService(PostMapper posts, FriendMapper friends, SensitiveWords words, ObjectMapper json, Clock clock,
                com.dageban.verify.Notifications notices) {
        this.notices = notices;
        this.posts = posts;
        this.friends = friends;
        this.words = words;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public long publish(Account account, PostController.Draft draft) {
        FriendService.requireStudent(account, true);
        String content = draft.content().strip();
        if (content.isEmpty() || content.codePointCount(0, content.length()) > 500) throw new BusinessException(VALIDATION);
        if (words.contains(content)) throw new BusinessException(SENSITIVE_WORD);
        Long g = draft.gatheringId();
        if (g != null) FriendService.requireOpen(friends.lockGathering(g), account.id(), LocalDateTime.now(clock));
        try {
            String images = json.writeValueAsString(draft.images() == null ? List.of() : draft.images());
            if (posts.insert(account.id(), g, content, images, LocalDateTime.now(clock)) != 1)
                throw new BusinessException(INVALID_STATE);
            return posts.insertedId();
        } catch (JsonProcessingException ex) { throw new BusinessException(INTERNAL); }
    }

    private View view(PostMapper.Row row, Account viewer, LocalDateTime now) {
        Card card = null;
        if (row.gatheringId() != null) {
            int remaining = Math.max(0, row.maxPeople() - row.currentPeople());
            boolean eligible = row.genderLimit() == 0 || viewer.verifyLevel() >= 2 && viewer.gender() == row.genderLimit();
            boolean canJoin = viewer.role() == 0 && row.memberId() == null && eligible && remaining > 0
                    && row.status() == 1 && row.startTime().isAfter(now);
            card = new Card(row.gatheringId(), row.title(), row.category(), row.startTime(), row.endTime(),
                    row.status(), row.currentPeople(), row.maxPeople(), remaining, canJoin);
        }
        try {
            List<String> images = row.imagesJson() == null ? List.of() : List.of(json.readValue(row.imagesJson(), String[].class));
            return new View(row.id(), row.authorId(), row.nickname(), row.avatar(), row.schoolCode(), row.content(),
                    images, row.createdAt(), card);
        } catch (JsonProcessingException ex) { throw new BusinessException(INTERNAL); }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<View> list(Account account, String school, Long gatheringId, int page, int size) {
        if (size > 50 || gatheringId != null && gatheringId <= 0) throw new BusinessException(VALIDATION);
        long offset = Page.offset(page, size);
        var query = new PostMapper.Query(account.id(), account.schoolCode(), account.role() != 0, school, gatheringId, null);
        var rows = posts.list(query, size, offset);
        LocalDateTime now = LocalDateTime.now(clock);
        return new Page<>(rows.stream().map(row -> view(row, account, now)).toList(), posts.count(query), page, size);
    }

    public View detail(Account account, long id) {
        var query = new PostMapper.Query(account.id(), account.schoolCode(), account.role() != 0, null, null, id);
        var rows = posts.list(query, 1, 0);
        if (rows.isEmpty()) throw new BusinessException(NOT_FOUND);
        return view(rows.get(0), account, LocalDateTime.now(clock));
    }

    @Transactional
    public void remove(Account account, long id) {
        FriendService.requireStudent(account, false);
        var state = posts.lock(id);
        if (state == null) throw new BusinessException(NOT_FOUND);
        if (state.authorId() != account.id()) throw new BusinessException(FORBIDDEN);
        if (state.status() != 1 || posts.remove(id, account.id()) != 1) throw new BusinessException(INVALID_STATE);
    }
}
