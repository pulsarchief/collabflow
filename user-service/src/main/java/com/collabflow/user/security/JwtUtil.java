package com.collabflow.user.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.collabflow.common.security.JwtSecretValidator;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;

@Component
public class JwtUtil {

    private static final Duration TOKEN_TTL = Duration.ofHours(24);

    @Value("${jwt.secret}")
    private String secret;

    private SecretKey getKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String userId, String email) {
        Instant issuedAt = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .claims(Map.of("email", email))
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(TOKEN_TTL)))
                .signWith(getKey())
                .compact();
    }

    @PostConstruct
    void validateSecret() {
        JwtSecretValidator.validate(secret);
    }
}
