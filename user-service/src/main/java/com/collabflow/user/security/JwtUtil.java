package com.collabflow.user.security;

import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.security.JwtVerifier;

import jakarta.annotation.PostConstruct;

@Component
public class JwtUtil {

    private static final Duration TOKEN_TTL = Duration.ofHours(24);

    @Value("${jwt.secret}")
    private String secret;

    private JwtVerifier verifier;

    public String generateToken(String userId, String email, PlatformRole platformRole) {
        return verifier.issue(UUID.fromString(userId), email, TOKEN_TTL,
                platformRole == null ? PlatformRole.USER : platformRole);
    }

    @PostConstruct
    void init() {
        this.verifier = JwtVerifier.create(secret);
    }
}
