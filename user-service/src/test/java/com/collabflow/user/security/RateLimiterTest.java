package com.collabflow.user.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.collabflow.common.exception.TooManyRequestsException;

class RateLimiterTest {

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    private final RateLimiter rateLimiter = new RateLimiter(redisTemplate);

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void stubCheckReturns(List<?> result) {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenReturn(result);
    }

    @Test
    void allowsWhenScriptReportsAllowed() {
        stubCheckReturns(List.of(1L, 0L));

        assertDoesNotThrow(() -> rateLimiter.ensureAllowed("login:1.2.3.4:a@example.com", 5,
                Duration.ofMinutes(15)));
    }

    @Test
    void blockedUsesRetryAfterFromScript() {
        stubCheckReturns(List.of(0L, 42L));

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> rateLimiter.ensureAllowed("login:1.2.3.4:a@example.com", 5, Duration.ofMinutes(15)));
        assertEquals(42L, ex.getRetryAfterSeconds());
    }

    @Test
    void ensureAllowedFailsClosedWhenRedisThrows() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("down"));

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> rateLimiter.ensureAllowed("login:1.2.3.4:a@example.com", 5, Duration.ofMinutes(15)));
        assertEquals(60L, ex.getRetryAfterSeconds());
    }

    @Test
    void recordFailureFailsClosedWhenRedisThrows() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("down"));

        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> rateLimiter.recordFailure("login:1.2.3.4:a@example.com"));
        assertEquals(60L, ex.getRetryAfterSeconds());
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void recordFailureUsesPrefixedKeyAndWindowInferredFromOperation() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenReturn(1L);

        rateLimiter.recordFailure("register:1.2.3.4:a@example.com");

        ArgumentCaptor<List<String>> keys = ArgumentCaptor.forClass(List.class);
        verify(redisTemplate).execute(any(RedisScript.class), keys.capture(), any(), any(),
                eq("3600000"), any());
        assertEquals(List.of("ratelimit:register:1.2.3.4:a@example.com"), keys.getValue());
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void recordFailureUsesLoginWindowForLoginKeys() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenReturn(1L);

        rateLimiter.recordFailure("login:1.2.3.4:a@example.com");

        verify(redisTemplate).execute(any(RedisScript.class), anyList(), any(), any(),
                eq("900000"), any());
    }
}
