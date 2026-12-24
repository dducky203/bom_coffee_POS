package com.bomcoffee.pos.auth;

import com.bomcoffee.pos.user.entity.User;
import com.bomcoffee.pos.user.repository.UserRepository;
import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {
    private static final String ACCOUNT_ID = "uid";
    private final UserRepository users;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.expiration-ms}")
    private long jwtExpirationMs;

    private SecretKey getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(
                java.util.Base64.getEncoder().encodeToString(jwtSecret.getBytes())
        );
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(User user) {
        return Jwts.builder()
                .subject(user.getUsername())
                .claim(ACCOUNT_ID, user.getId())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtExpirationMs))
                .signWith(getSigningKey())
                .compact();
    }

    public Optional<User> authenticate(String token) {
        Claims claims;
        Long accountId;
        try {
            claims = Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
            accountId = claims.get(ACCOUNT_ID, Long.class);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Rejected invalid authentication token");
            return Optional.empty();
        }
        if (claims.getSubject() == null || claims.getSubject().isBlank()) return Optional.empty();
        // Accounts created after rollout always require the signed account ID.
        return users.findByUsername(claims.getSubject()).filter(User::isActive)
                .filter(user -> accountId == null ? !Boolean.TRUE.equals(user.getRequireBoundToken()) : accountId.equals(user.getId()));
    }
}
