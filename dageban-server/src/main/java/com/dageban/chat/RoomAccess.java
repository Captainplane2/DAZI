package com.dageban.chat;

import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
class RoomAccess {
    private final Clock clock;
    private final ChatMapper mapper;

    RoomAccess(Clock clock, ChatMapper mapper) {
        this.clock = clock;
        this.mapper = mapper;
    }

    ChatMapper.Access current(long id, long userId) {
        var access = mapper.access(id, userId, LocalDateTime.now(clock));
        if (access == null) throw new BusinessException(ErrorCode.FORBIDDEN);
        return access;
    }
}
