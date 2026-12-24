package com.bomcoffee.pos.config;

import com.bomcoffee.pos.auth.JwtTokenProvider;
import com.bomcoffee.pos.user.service.UserDeleted;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
@Slf4j
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private static final String ACCOUNT_ID = "accountId";
    private final JwtTokenProvider jwt;
    private final ConcurrentMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    @Value("${app.cors.allowed-origin-patterns:http://localhost:5173}")
    private String[] allowedOrigins;

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null) return message;
                if (StompCommand.CONNECT.equals(accessor.getCommand())) {
                    String header = accessor.getFirstNativeHeader("Authorization");
                    String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
                    if (token == null) throw new SecurityException("WebSocket authentication required");
                    var user = jwt.authenticate(token)
                            .orElseThrow(() -> new SecurityException("WebSocket authentication required"));
                    var attributes = accessor.getSessionAttributes();
                    if (attributes != null) attributes.put(ACCOUNT_ID, user.getId());
                    accessor.setUser(new UsernamePasswordAuthenticationToken(user, null,
                            java.util.List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().getName()))));
                }
                if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    if (accessor.getUser() == null) throw new SecurityException("WebSocket authentication required");
                    String destination = accessor.getDestination();
                    if (destination == null || !destination.matches("/topic/(kds|tables|qr-requests|orders/\\d+)") ||
                            destination.equals("/topic/qr-requests") && accessor.getUser() instanceof UsernamePasswordAuthenticationToken auth &&
                                    auth.getAuthorities().stream().noneMatch(role -> java.util.Set.of("ROLE_ADMIN", "ROLE_WAITER", "ROLE_CASHIER", "ROLE_BARTENDER").contains(role.getAuthority())))
                        throw new SecurityException("WebSocket subscription denied");
                }
                return message;
            }
        });
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sockets.put(session.getId(), session);
                try {
                    super.afterConnectionEstablished(session);
                } catch (Exception ex) {
                    sockets.remove(session.getId(), session);
                    throw ex;
                }
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sockets.remove(session.getId(), session);
                super.afterConnectionClosed(session, status);
            }
        });
    }

    @TransactionalEventListener
    public void disconnectDeletedAccount(UserDeleted event) {
        for (WebSocketSession session : sockets.values()) {
            if (!event.userId().equals(session.getAttributes().get(ACCOUNT_ID)) || !session.isOpen()) continue;
            try {
                session.close(CloseStatus.POLICY_VIOLATION);
            } catch (IOException | IllegalStateException ex) {
                log.debug("Failed to close WebSocket session {} for a deleted account", session.getId(), ex);
            }
        }
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // Topic prefix for broadcasting
        config.enableSimpleBroker("/topic");
        // Prefix for messages sent from client to server
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(allowedOrigins)
                .withSockJS();
    }
}
