package com.dageban.verify;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class Notifications {
    public record Notice(long id, String notifyType, String title, String content, long refId, LocalDateTime createdAt) {}
    public record Delivery(long userId, Notice data) {}

    private final StudentVerifyMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    Notifications(StudentVerifyMapper mapper, ApplicationEventPublisher events, Clock clock) {
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void send(long userId, String type, String title, String content, long refId) {
        var time = LocalDateTime.now(clock).withNano(0);
        mapper.insertNotice(userId, type, title, content, refId, time);
        events.publishEvent(new Delivery(userId, new Notice(mapper.noticeId(), type, title, content, refId, time)));
    }
}
