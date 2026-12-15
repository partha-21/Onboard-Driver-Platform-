package com.ridex.onboarding.application.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** Per-key fixed-window limiter. Protects model spend and abuse; swap for a shared store when scaled out. */
public class FixedWindowRateLimiter {
    private record Window(Instant start, int count) { }

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Window> windows = new HashMap<>();

    public FixedWindowRateLimiter(int maxRequests, Duration window, Clock clock) {
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    public synchronized boolean tryAcquire(String key) {
        Instant now = clock.instant();
        windows.entrySet().removeIf(e -> !now.isBefore(e.getValue().start().plus(window)));
        Window current = windows.get(key);
        if (current == null) {
            windows.put(key, new Window(now, 1));
            return true;
        }
        if (current.count() >= maxRequests) return false;
        windows.put(key, new Window(current.start(), current.count() + 1));
        return true;
    }
}
