package com.bomcoffee.pos.config;

import com.bomcoffee.pos.auth.JwtTokenProvider;
import com.bomcoffee.pos.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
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

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final JwtTokenProvider jwt;
    private final UserRepository users;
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
                    if (token == null || !jwt.validateToken(token)) throw new SecurityException("WebSocket authentication required");
                    var user = users.findByUsername(jwt.getUsernameFromToken(token))
                            .orElseThrow(() -> new SecurityException("WebSocket user not found"));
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
