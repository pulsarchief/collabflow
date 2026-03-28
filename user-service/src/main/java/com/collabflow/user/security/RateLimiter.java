package com.collabflow.user.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import com.collabflow.common.exception.TooManyRequestsException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Distributed sliding-window limiter for authentication failures, backed by
 * Redis sorted sets and atomic Lua scripts. Keys are
 * {@code ratelimit:{operation}:{ip}:{normalizedEmail}} where the caller-supplied
 * key already carries the {@code login:}/{@code register:} operation prefix.
 * Fails closed (429) when Redis is unavailable.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimiter {

    private static final long LOGIN_WINDOW_MS = 900_000L;
    private static final long REGISTER_WINDOW_MS = 3_600_000L;

    private static final String CHECK_SCRIPT = """
            redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, '(' .. ARGV[2])
            local count = redis.call('ZCARD', KEYS[1])
            if count >= tonumber(ARGV[4]) then
              local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
              local retry = math.max(1, math.ceil((tonumber(oldest[2]) + tonumber(ARGV[3]) - tonumber(ARGV[1])) / 1000.0))
              return {0, retry}
            end
            return {1, 0}
            """;

    private static final String RECORD_SCRIPT = """
            redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, '(' .. ARGV[2])
            redis.call('ZADD', KEYS[1], ARGV[1], ARGV[1] .. ':' .. ARGV[4])
            redis.call('PEXPIRE', KEYS[1], ARGV[3])
            return redis.call('ZCARD', KEYS[1])
            """;

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript CHECK = createScript(CHECK_SCRIPT, List.class);
    private static final DefaultRedisScript<Long> RECORD = createScript(RECORD_SCRIPT, Long.class);

    private final StringRedisTemplate redisTemplate;

    public void ensureAllowed(String key, int maxFailures, Duration window) {
        long now = Instant.now().toEpochMilli();
        long windowMs = window.toMillis();
        long cutoff = now - windowMs;
        List<?> result;
        try {
            result = (List<?>) redisTemplate.execute(CHECK, List.of(redisKey(key)),
                    String.valueOf(now), String.valueOf(cutoff),
                    String.valueOf(windowMs), String.valueOf(maxFailures));
        } catch (DataAccessException e) {
            throw failClosed("ensureAllowed", key, e);
        }
        long allowed = result == null || result.isEmpty() ? 0L : ((Number) result.get(0)).longValue();
        if (allowed == 1L) {
            return;
        }
        long retryAfter = result != null && result.size() > 1 && result.get(1) instanceof Number number
                ? number.longValue() : 60L;
        throw new TooManyRequestsException("Too many attempts. Please try again later.",
                Math.max(1, retryAfter));
    }

    public void recordFailure(String key) {
        long now = Instant.now().toEpochMilli();
        long windowMs = windowForKey(key);
        long cutoff = now - windowMs;
        try {
            redisTemplate.execute(RECORD, List.of(redisKey(key)),
                    String.valueOf(now), String.valueOf(cutoff),
                    String.valueOf(windowMs), UUID.randomUUID().toString());
        } catch (DataAccessException e) {
            throw failClosed("recordFailure", key, e);
        }
    }

    private TooManyRequestsException failClosed(String operation, String key, DataAccessException e) {
        log.error("Rate limiter Redis failure in {} for key {}: {}", operation, key, e.toString());
        return new TooManyRequestsException("Too many attempts. Please try again later.", 60L);
    }

    private String redisKey(String key) {
        return "ratelimit:" + key;
    }

    private long windowForKey(String key) {
        return key.startsWith("register:") ? REGISTER_WINDOW_MS : LOGIN_WINDOW_MS;
    }

    @SuppressWarnings("unchecked")
    private static <T> DefaultRedisScript<T> createScript(String script, Class<T> resultType) {
        DefaultRedisScript<T> redisScript = new DefaultRedisScript<>();
        redisScript.setScriptText(script);
        redisScript.setResultType(resultType);
        return redisScript;
    }
}
