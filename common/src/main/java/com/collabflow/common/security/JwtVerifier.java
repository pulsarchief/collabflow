package com.collabflow.common.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.util.UuidParser;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;

public final class JwtVerifier {

    private final SecretKey signingKey;

    private JwtVerifier(SecretKey signingKey) {
        this.signingKey = signingKey;
    }

    public static JwtVerifier create(String secret) {
        JwtSecretValidator.validate(secret);
        return new JwtVerifier(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)));
    }

    public AuthenticatedUser verify(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();
        if (!UuidParser.isValid(subject)) {
            throw new MalformedJwtException("Invalid token subject");
        }

        return new AuthenticatedUser(UUID.fromString(subject), claims.get("email", String.class),
                parsePlatformRole(claims.get("platformRole", String.class)));
    }

    private PlatformRole parsePlatformRole(String claim) {
        if (claim == null) {
            return PlatformRole.USER;
        }
        try {
            return PlatformRole.valueOf(claim);
        } catch (IllegalArgumentException e) {
            return PlatformRole.USER;
        }
    }

    public String issue(UUID userId, String email, Duration ttl) {
        return issue(userId, email, ttl, PlatformRole.USER);
    }

    public String issue(UUID userId, String email, Duration ttl, PlatformRole platformRole) {
        Instant issuedAt = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("email", email)
                .claim("platformRole", (platformRole == null ? PlatformRole.USER : platformRole).name())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(ttl)))
                .signWith(signingKey)
                .compact();
    }
}
