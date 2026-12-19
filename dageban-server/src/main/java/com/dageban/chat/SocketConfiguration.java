package com.dageban.chat;

import com.dageban.auth.SocketAuth;
import com.dageban.auth.UserMapper;
import com.dageban.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

@Configuration
@EnableWebSocket
class SocketConfiguration implements WebSocketConfigurer, HandshakeInterceptor {
    private final SocketAuth auth;
    private final RoomAccess rooms;
    private final RealtimeHandler handler;
    private final UserMapper users;
    private final String[] origins;

    SocketConfiguration(SocketAuth auth, RoomAccess rooms, RealtimeHandler handler, UserMapper users,
                        @Value("${WS_ALLOWED_ORIGINS:}") String[] origins) {
        this.auth = auth;
        this.rooms = rooms;
        this.handler = handler;
        this.users = users;
        this.origins = origins;
        for (String origin : origins) {
            if (!origin.matches("(?:https?|capacitor)://[a-zA-Z0-9.-]+(?::[0-9]{1,5})?")) {
                throw new IllegalArgumentException("WS 来源须逐个配置完整来源，不能使用通配符");
            }
        }
    }

    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/notify", "/ws/chat/{gatheringId}")
                .addInterceptors(this).setAllowedOrigins(origins);
    }

    @Override public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                              WebSocketHandler handler, Map<String, Object> attributes) {
        try {
            var uri = UriComponentsBuilder.fromUri(request.getURI()).build(true);
            long userId = auth.authenticate(uri.getQueryParams().getFirst("token"));
            attributes.put("userId", userId);
            attributes.put("account", users.byId(userId));
            if (!"/ws/notify".equals(uri.getPath())) {
                long id = Long.parseLong(uri.getPathSegments().get(2));
                var access = rooms.current(id, userId);
                access.requireReadable();
                attributes.put("gatheringId", id);
            }
            return true;
        } catch (BusinessException ex) {
            response.setStatusCode(HttpStatus.valueOf(ex.error().code() / 100));
        } catch (IllegalArgumentException ex) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
        }
        return false;
    }

    @Override public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                          WebSocketHandler handler, Exception exception) {}
}
