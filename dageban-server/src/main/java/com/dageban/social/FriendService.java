package com.dageban.social;

import com.dageban.auth.UserMapper.Account;
import com.dageban.common.BusinessException;
import com.dageban.common.Page;
import com.dageban.social.FriendMapper.*;
import com.dageban.verify.Notifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;
import static com.dageban.common.ErrorCode.*;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
class FriendService {
    private final FriendMapper mapper;
    private final Notifications notices;
    private final Clock clock;

    FriendService(FriendMapper mapper, Notifications notices, Clock clock) {
        this.mapper = mapper;
        this.notices = notices;
        this.clock = clock;
    }

    static void requireStudent(Account account, boolean verified) {
        if (account.role() != 0) throw new BusinessException(FORBIDDEN);
        if (verified && account.verifyLevel() < 2) throw new BusinessException(LEVEL_REQUIRED);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Item> list(Account account, int status, int page, int size) {
        requireStudent(account, false);
        if (status < 0 || status > 1 || size > 50) throw new BusinessException(VALIDATION);
        long offset = Page.offset(page, size);
        return new Page<>(mapper.list(account.id(), status, size, offset), mapper.count(account.id(), status), page, size);
    }

    private record Pair(Student actor, Student target, Link outgoing, Link incoming) {
        boolean mutual() {
            return outgoing != null && incoming != null && outgoing.status() == 1 && incoming.status() == 1;
        }
        void checkTarget() {
            if (target.role() != 0 || target.status() != 1) throw new BusinessException(FORBIDDEN);
        }
    }

    // 双方用户主键是互斥点，即使关系尚不存在，交叉申请也会串行执行。
    private Pair lockPair(long uid, long other) {
        if (uid == other) throw new BusinessException(VALIDATION);
        long lo = Math.min(uid, other), hi = Math.max(uid, other);
        Student first = mapper.lockStudent(lo), second = mapper.lockStudent(hi);
        if (first == null || second == null) throw new BusinessException(NOT_FOUND);
        Link forward = mapper.lock(lo, hi), reverse = mapper.lock(hi, lo);
        Pair pair = uid == lo ? new Pair(first, second, forward, reverse) : new Pair(second, first, reverse, forward);
        if (pair.actor.status() != 1) throw new BusinessException(BANNED);
        return pair;
    }

    private Pair current(Account account, long id, boolean handling) {
        requireStudent(account, false);
        Link hint = mapper.locate(id);
        if (hint == null) throw new BusinessException(NOT_FOUND);
        Pair pair = lockPair(hint.userId(), hint.friendId());
        // 旧 ID 仅用于定位；等待期间可能已解除、重建，不能只看双方用户 ID。
        Link link = pair.outgoing;
        if (link == null || link.id() != id) throw new BusinessException(NOT_FOUND);
        if ((handling ? link.friendId() : link.userId()) != account.id()) throw new BusinessException(FORBIDDEN);
        return pair;
    }

    private void clear(Link link) {
        if (link == null) return;
        if (link.status() != 2) throw new BusinessException(DUPLICATE);
        if (mapper.clearRejected(link.id()) != 1) throw new BusinessException(INVALID_STATE);
    }

    public long apply(Account account, long other, long g) {
        requireStudent(account, true);
        Gathering source = mapper.lockGathering(g);
        if (source == null) throw new BusinessException(NOT_FOUND);
        long uid = account.id();
        Pair pair = lockPair(uid, other);
        pair.checkTarget();
        if (source.status() != 4 || !Integer.valueOf(1).equals(mapper.attendance(g, uid))
                || !Integer.valueOf(1).equals(mapper.attendance(g, other))) throw new BusinessException(FORBIDDEN);
        clear(pair.outgoing);
        clear(pair.incoming);
        if (mapper.insert(uid, other, g, 0, LocalDateTime.now(clock)) != 1) throw new BusinessException(INVALID_STATE);
        long id = mapper.insertedId();
        notices.send(other, "FRIEND_REQUEST", "好友申请", "同局搭子申请添加你为好友", id);
        return id;
    }

    public void handle(Account account, long id, int status) {
        Pair pair = current(account, id, true);
        if (pair.outgoing.status() != 0 || pair.incoming != null || mapper.decide(id, status) != 1)
            throw new BusinessException(INVALID_STATE);
        if (status == 1 && mapper.insert(account.id(), pair.outgoing.userId(), pair.outgoing.sourceGatheringId(),
                1, LocalDateTime.now(clock)) != 1) throw new BusinessException(INVALID_STATE);
    }

    public void remove(Account account, long id) {
        Pair pair = current(account, id, false);
        if (!pair.mutual() || mapper.remove(id, pair.incoming.id()) != 2) throw new BusinessException(INVALID_STATE);
    }

    static void requireOpen(Gathering gathering, long uid, LocalDateTime now) {
        if (gathering == null) throw new BusinessException(NOT_FOUND);
        if (gathering.initiatorId() != uid) throw new BusinessException(FORBIDDEN);
        if (gathering.status() != 1 || gathering.currentPeople() >= gathering.maxPeople()
                || !gathering.startTime().isAfter(now)) throw new BusinessException(INVALID_STATE);
    }

    public void invite(Account account, long other, long g) {
        requireStudent(account, true);
        Gathering gathering = mapper.lockGathering(g);
        Pair pair = lockPair(account.id(), other);
        if (!pair.mutual()) throw new BusinessException(FORBIDDEN, "已不是好友，请重新添加好友");
        requireOpen(gathering, account.id(), LocalDateTime.now(clock));
        pair.checkTarget();
        Student target = pair.target;
        if (gathering.schoolScope() == 1 && !gathering.initiatorSchool().equals(target.schoolCode()))
            throw new BusinessException(FORBIDDEN);
        if (gathering.genderLimit() != 0 && (target.verifyLevel() < 2 || gathering.genderLimit() != target.gender()))
            throw new BusinessException(FORBIDDEN);
        if (mapper.attendance(g, other) != null) throw new BusinessException(DUPLICATE);
        notices.send(other, "FRIEND_INVITE", "好友邀约", "好友邀请你参加组局", g);
    }
}
