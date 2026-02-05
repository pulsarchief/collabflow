package com.collabflow.user.security;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.collabflow.common.exception.TooManyRequestsException;

/**
 * Small in-memory sliding-window limiter for auth failures. Keyed by client IP +
 * normalized email, so an attacker cannot lock out other users by guessing their
 * address, and a spray against one account from many IPs is still limited per IP.
 */
@Component
public class RateLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final ConcurrentHashMap<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    /** Rejects the request if too many recent failures were recorded for this key. */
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
            if (failures.size() > MAX_TRACKED_KEYS) {
                failures.clear();
            }
        }
    }

    /** Records one failed attempt. Successful logins/registrations are never recorded. */
    public void recordFailure(String key) {
        Deque<Instant> attempts = failures.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (attempts) {
            attempts.addLast(Instant.now());
        }
    }
}
