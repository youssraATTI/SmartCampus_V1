package com.smartcampus.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtTokenService {

    @org.springframework.beans.factory.annotation.Autowired
    private com.smartcampus.service.LoginService users;
    private final SecretKey key;
    private final long ttlSeconds;

    public JwtTokenService(
            @Value("${smartcampus.auth.jwt-secret}") String secret,
            @Value("${smartcampus.auth.jwt-ttl-seconds:3600}") long ttlSeconds) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 characters");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttlSeconds = ttlSeconds;
    }

    public String generate(String email, UserRole role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key)
                .compact();
    }

    public JwtClaims validate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        String role = claims.get("role", String.class);
        String email=claims.getSubject().trim().toLowerCase(java.util.Locale.ROOT);
        if(users!=null && (users.isLocked(email) || !role.equals(users.findRole(email))))
            throw new IllegalArgumentException("Session expirée.");
        return new JwtClaims(email, UserRole.fromString(role));
    }

    public record JwtClaims(String email, UserRole role) {}
}