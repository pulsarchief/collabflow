package com.collabflow.common.security;

import java.nio.charset.StandardCharsets;

public final class JwtSecretValidator {

    private static final String LEAKED_DEFAULT = "THIS_IS_A_VERY_SECURE_256_BIT_SECRET_KEY_FOR_JWT";

    private JwtSecretValidator() {
    }

    public static void validate(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET must not be blank");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        }
        if (LEAKED_DEFAULT.equals(secret)) {
            throw new IllegalStateException("JWT_SECRET was never rotated; the committed default is forbidden");
        }
    }
}
