package com.collabflow.user.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.collabflow.common.exception.TooManyRequestsException;

class RateLimiterTest {

    private final RateLimiter rateLimiter = new RateLimiter();

    @Test
    void allowsAttemptsBelowLimit() {
        rateLimiter.recordFailure("1.2.3.4:a@example.com");
        rateLimiter.recordFailure("1.2.3.4:a@example.com");

        assertDoesNotThrow(() -> rateLimiter.ensureAllowed(
                "1.2.3.4:a@example.com", 5, Duration.ofMinutes(15)));
    }

    @Test
    void blocksAttemptsAtLimitAndReportsRetryAfter() {
        for (int i = 0; i < 3; i++) {
            rateLimiter.recordFailure("key");
        }

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> rateLimiter.ensureAllowed("key", 3, Duration.ofHours(1)));
        assertTrue(ex.getRetryAfterSeconds() > 0);
    }

    @Test
    void failuresAgeOutOfTheWindow() throws InterruptedException {
        rateLimiter.recordFailure("key");
        Thread.sleep(60);

        assertDoesNotThrow(() -> rateLimiter.ensureAllowed("key", 1, Duration.ofMillis(30)));
    }

    @Test
    void trackedKeysStayBoundedUnderFlood() {
        for (int i = 0; i < 10_500; i++) {
            rateLimiter.recordFailure("key-" + i);
        }

        rateLimiter.ensureAllowed("new-key", 5, Duration.ofMinutes(15));

        Map<?, ?> failures = (Map<?, ?>) ReflectionTestUtils.getField(rateLimiter, "failures");
        assertTrue(failures.size() <= 10_000);
    }

    @Test
    void keysAreIndependent() {
        rateLimiter.recordFailure("key-a");

        assertDoesNotThrow(() -> rateLimiter.ensureAllowed("key-b", 1, Duration.ofMinutes(5)));
    }
}
