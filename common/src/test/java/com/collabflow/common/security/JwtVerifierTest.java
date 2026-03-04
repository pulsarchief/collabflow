package com.collabflow.common.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;

import com.collabflow.common.enums.PlatformRole;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class JwtVerifierTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hmac-256!!";

    private final JwtVerifier verifier = JwtVerifier.create(SECRET);

    @Test
    void issuedTokenVerifiesBackToSameUser() {
        UUID userId = UUID.randomUUID();

        String token = verifier.issue(userId, "alice@example.com", Duration.ofHours(1));
        AuthenticatedUser user = verifier.verify(token);

        assertEquals(userId, user.userId());
        assertEquals("alice@example.com", user.email());
    }

    @Test
    void platformRoleRoundsTripAndDefaultsToUser() {
        UUID userId = UUID.randomUUID();

        String adminToken = verifier.issue(userId, "admin@example.com", Duration.ofHours(1),
                PlatformRole.PLATFORM_ADMIN);
        assertEquals(PlatformRole.PLATFORM_ADMIN, verifier.verify(adminToken).platformRole());

        String legacyToken = verifier.issue(userId, "alice@example.com", Duration.ofHours(1));
        assertEquals(PlatformRole.USER, verifier.verify(legacyToken).platformRole());
    }

    @Test
    void tokenWithoutPlatformRoleClaimDefaultsToUser() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();

        assertEquals(PlatformRole.USER, verifier.verify(token).platformRole());
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = verifier.issue(UUID.randomUUID(), "alice@example.com", Duration.ofHours(1));
        JwtVerifier other = JwtVerifier.create("another-secret-that-is-also-long-enough-123456!!");

        assertThrows(JwtException.class, () -> other.verify(token));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = verifier.issue(UUID.randomUUID(), "alice@example.com", Duration.ofMinutes(-5));

        assertThrows(JwtException.class, () -> verifier.verify(token));
    }

    @Test
    void nonUuidSubjectIsRejected() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("not-a-uuid")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();

        assertThrows(JwtException.class, () -> verifier.verify(token));
    }

    @Test
    void garbageTokenIsRejected() {
        assertThrows(JwtException.class, () -> verifier.verify("garbage"));
    }
}
