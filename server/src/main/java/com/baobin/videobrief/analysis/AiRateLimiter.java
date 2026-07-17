package com.baobin.videobrief.analysis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AiRateLimiter {

    private final TokenBucket global;
    private final int userCapacity;
    private final Map<Long, TokenBucket> users = new ConcurrentHashMap<>();

    public AiRateLimiter(@Value("${videobrief.rate-limit.user-per-minute:6}") int userCapacity,
                         @Value("${videobrief.rate-limit.global-per-minute:60}") int globalCapacity) {
        this.userCapacity = Math.max(1, userCapacity);
        this.global = new TokenBucket(Math.max(this.userCapacity, globalCapacity));
    }

    public void acquire(Long userId) {
        if (!global.tryAcquire() || !users.computeIfAbsent(userId, ignored -> new TokenBucket(userCapacity)).tryAcquire()) {
            throw new IllegalStateException("AI request limit reached. Wait a moment and try again");
        }
    }

    private static final class TokenBucket {
        private final int capacity;
        private double tokens;
        private Instant updated = Instant.now();

        private TokenBucket(int capacity) {
            this.capacity = capacity;
            this.tokens = capacity;
        }

        synchronized boolean tryAcquire() {
            Instant now = Instant.now();
            double refill = Duration.between(updated, now).toMillis() / 60_000d * capacity;
            tokens = Math.min(capacity, tokens + refill);
            updated = now;
            if (tokens < 1d) return false;
            tokens -= 1d;
            return true;
        }
    }
}
