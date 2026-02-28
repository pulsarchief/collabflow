package com.collabflow.user.security;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.collabflow.common.exception.TooManyRequestsException;

/**
 * Sliding-window limiter for authentication failures, keyed by client IP and normalized email.
 */
@Component
public class RateLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final ConcurrentHashMap<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public void ensureAllowed(String key, int maxFailures, Duration window) {
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);
        Deque<Instant> attempts = failures.computeIfAbsent(key, ignored -> new ArrayDeque<>());

        synchronized (attempts) {
            while (!attempts.isEmpty() && attempts.peekFirst().isBefore(cutoff)) {
                attempts.pollFirst();
            }
            if (attempts.size() >= maxFailures) {
                long retryAfter = Duration.between(now, attempts.peekFirst().plus(window)).toSeconds() + 1;
                throw new TooManyRequestsException("Too many attempts. Please try again later.",
                        Math.max(1, retryAfter));
            }
        }

        if (failures.size() > MAX_TRACKED_KEYS) {
            failures.entrySet().removeIf(entry -> {
                Deque<Instant> deque = entry.getValue();
                synchronized (deque) {
                    return deque.isEmpty();
                }
            });
            while (failures.size() > MAX_TRACKED_KEYS) {
                String oldestKey = null;
                Instant oldestAttempt = null;
                for (var entry : failures.entrySet()) {
                    Instant lastAttempt;
                    synchronized (entry.getValue()) {
                        lastAttempt = entry.getValue().peekLast();
                    }
                    if (lastAttempt != null && (oldestAttempt == null || lastAttempt.isBefore(oldestAttempt))) {
                        oldestKey = entry.getKey();
                        oldestAttempt = lastAttempt;
                    }
                }
                if (oldestKey == null) {
                    break;
                }
                failures.remove(oldestKey);
            }
        }
    }

    public void recordFailure(String key) {
        Deque<Instant> attempts = failures.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (attempts) {
            attempts.addLast(Instant.now());
        }
    }
}
