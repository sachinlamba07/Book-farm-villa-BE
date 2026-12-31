package com.bookfarmvilla.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory per-IP rate limiter for public forgot-password submissions.
 * Default: max 5 requests per 15 minutes per client IP.
 */
@Component
public class ForgotPasswordRateLimiter {

    public static final int MAX_REQUESTS = 5;
    public static final Duration WINDOW = Duration.ofMinutes(15);

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong calls = new AtomicLong();
    private final Clock clock;

    public ForgotPasswordRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean allow(String key) {
        String safeKey = (key == null || key.isBlank()) ? "unknown" : key.trim();
        Instant now = Instant.now(clock);
        if (calls.incrementAndGet() % 256 == 0) {
            windows.entrySet().removeIf(entry ->
                    Duration.between(entry.getValue().startedAt(), now)
                            .compareTo(WINDOW.multipliedBy(2)) >= 0);
        }
        Window window = windows.compute(safeKey, (ignored, current) -> {
            if (current == null || Duration.between(current.startedAt(), now).compareTo(WINDOW) >= 0) {
                return new Window(now, 1);
            }
            return new Window(current.startedAt(), current.count() + 1);
        });
        return window.count() <= MAX_REQUESTS;
    }

    private record Window(Instant startedAt, int count) {
    }
}
