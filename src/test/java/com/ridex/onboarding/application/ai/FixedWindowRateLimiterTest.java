package com.ridex.onboarding.application.ai;

import com.ridex.onboarding.support.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.ridex.onboarding.support.TestData.NOW;
import static org.junit.jupiter.api.Assertions.*;

class FixedWindowRateLimiterTest {

    @Test
    void allowsUpToTheLimitThenBlocksUntilTheWindowResets() {
        TestClock clock = new TestClock(NOW);
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(3, Duration.ofMinutes(1), clock);
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));

        clock.advance(Duration.ofSeconds(59));
        assertFalse(limiter.tryAcquire("a"));
        clock.advance(Duration.ofSeconds(2));
        assertTrue(limiter.tryAcquire("a"));
    }

    @Test
    void keysAreIndependent() {
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(1, Duration.ofMinutes(1), new TestClock(NOW));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("b"));
    }
}
