package com.collabflow.common.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class JwtSecretValidatorTest {

    @Test
    void rejectsBlankSecret() {
        assertThrows(IllegalStateException.class, () -> JwtSecretValidator.validate(" "));
        assertThrows(IllegalStateException.class, () -> JwtSecretValidator.validate(null));
    }

    @Test
    void rejectsShortSecret() {
        assertThrows(IllegalStateException.class,
                () -> JwtSecretValidator.validate("too-short-secret"));
    }

    @Test
    void rejectsFormerCommittedDefault() {
        assertThrows(IllegalStateException.class, () -> JwtSecretValidator.validate(
                "THIS_IS_A_VERY_SECURE_256_BIT_SECRET_KEY_FOR_JWT"));
    }

    @Test
    void acceptsLongRandomSecret() {
        assertDoesNotThrow(
                () -> JwtSecretValidator.validate("a-long-enough-random-secret-for-tests-0123456789"));
    }
}
