package com.dageban.chat;

import com.dageban.auth.SocketAuth;
import com.fasterxml.jackson.databind.JsonNode;
import com.dageban.auth.UserMapper;
import com.dageban.common.BusinessException;
import com.dageban.common.ErrorCode;
import com.dageban.verify.Notifications;
import com.dageban.gathering.GatheringService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
class RealtimeHandler extends TextWebSocketHandler {
    private final Map<String, Peer> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper json;
    private final Clock clock;
    private final SocketAuth auth;
    private final RoomAccess rooms;
    private final ChatService chats;

    RealtimeHandler(ObjectMapper json, Clock clock, SocketAuth auth, RoomAccess rooms, ChatService chats) {
        this.json = json;
        this.clock = clock;
        this.auth = auth;
        this.rooms = rooms;
        this.chats = chats;
    }

    private class Peer {
        final WebSocketSession socket;
        final long userId;
        final Long gatheringId;
        final UserMapper.Account account;

        Peer(WebSocketSession socket) {
            this.socket = socket;
            userId = (long) socket.getAttributes().get("userId");
            gatheringId = (Long) socket.getAttributes().get("gatheringId");
            account = (UserMapper.Account) socket.getAttributes().get("account");
        }

        synchronized void send(Object frame) {
            if (sessions.get(socket.getId()) != this) return;
            try {
                socket.sendMessage(new TextMessage(json.writeValueAsString(frame)));
            } catch (IOException | IllegalStateException ex) {
                close();
            }
        }

        synchronized void terminal(String type, String reason) {
            send(Map.of("type", type, "reason", reason));
            close();
        }

        synchronized void close() {
            sessions.remove(socket.getId(), this);
            try {
                if (socket.isOpen()) socket.close(CloseStatus.POLICY_VIOLATION);
            } catch (IOException ignored) { }
        }

        boolean allowed() {
            try {
                auth.requireActive(userId);
                if (gatheringId != null) {
                    var access = rooms.current(gatheringId, userId);
                    if (access.locked()) {
                        terminal("ROOM_LOCKED", access.restriction());
                        return false;
                    }
                }
                return true;
            } catch (BusinessException ex) {
                if (ex.error() == ErrorCode.BANNED) terminal("KICKED", "BANNED");
                else close();
                return false;
            }
        }
    }

    @Override public void afterConnectionEstablished(WebSocketSession socket) {
        var peer = new Peer(socket);
        sessions.put(socket.getId(), peer);
        peer.allowed();
    }

    @Override public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        sessions.remove(socket.getId());
    }

    @Override public void handleTransportError(WebSocketSession socket, Throwable ex) {
        var peer = sessions.get(socket.getId());
        if (peer != null) peer.close();
    }

    @Override protected void handleTextMessage(WebSocketSession socket, TextMessage message) {
        var peer = sessions.get(socket.getId());
        if (peer == null || !peer.allowed()) return;
        try {
            var frame = json.readTree(message.getPayload());
            if ("PING".equals(frame.path("type").asText())) {
                peer.send(Map.of("type", "PONG", "ts", clock.millis()));
                return;
            }
            if (peer.gatheringId != null && Set.of("TEXT", "IMAGE", "LOCATION").contains(frame.path("type").asText())) {
                String type = frame.path("type").asText();
                String content = frame.path("content").textValue();
                chats.send(peer.gatheringId, peer.account, type, content, frame.get("extra"),
                        frame.path("clientMsgId").asText(null));
                return;
            }
            throw new BusinessException(ErrorCode.VALIDATION);
        } catch (JsonProcessingException ex) {
            peer.send(Map.of("type", "ERROR", "code", 40001, "message", ErrorCode.VALIDATION.message()));
        } catch (BusinessException ex) {
            peer.send(Map.of("type", "ERROR", "code", ex.error().code(), "message", ex.getMessage()));
        }
    }

    private void broadcast(long gatheringId, Object frame) {
        for (var peer : sessions.values()) {
            if (peer.gatheringId != null && peer.gatheringId == gatheringId
                    && peer.allowed()) peer.send(frame);
        }
    }

    @TransactionalEventListener
    public void message(ChatService.Sent event) {
        broadcast(event.gatheringId(), Map.of("type", "MESSAGE", "data", event.data()));
    }

    @TransactionalEventListener
    public void recalled(ChatService.Recalled event) {
        broadcast(event.gatheringId(), Map.of("type", "RECALL", "data", event.data()));
    }

    @TransactionalEventListener
    public void blocked(ChatService.Blocked event) {
        for (var peer : sessions.values()) {
            if (peer.gatheringId != null && peer.gatheringId == event.gatheringId() && peer.userId == event.userId()) {
                peer.terminal("ROOM_LOCKED", "BLOCKED");
            }
        }
    }

    @TransactionalEventListener
    public void room(GatheringService.RoomChanged event) {
        for (var peer : sessions.values()) {
            if (peer.gatheringId != null && peer.gatheringId == event.gatheringId() && peer.allowed()
                    && event.members().contains(peer.userId)) {
                peer.send(Map.of("type", "SYSTEM", "content", event.content()));
            }
        }
    }

    @TransactionalEventListener
    public void notifyUser(Notifications.Delivery event) {
        for (var peer : sessions.values()) {
            if (peer.userId == event.userId() && peer.gatheringId == null) {
                peer.send(Map.of("type", "NOTIFY", "data", event.data()));
            }
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void kick(SocketAuth.Banned event) {
        for (var peer : sessions.values()) {
            if (peer.userId == event.userId()) {
                peer.terminal("KICKED", "BANNED");
            }
        }
    }
}
