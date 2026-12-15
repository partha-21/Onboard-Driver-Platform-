package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.support.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.ridex.onboarding.support.TestData.NOW;
import static org.junit.jupiter.api.Assertions.*;

class CircuitBreakerTest {

    @Test
    void opensAfterTheFailureThresholdAndBlocksCalls() {
        TestClock clock = new TestClock(NOW);
        CircuitBreaker cb = new CircuitBreaker(3, Duration.ofSeconds(60), clock);
        cb.recordFailure();
        cb.recordFailure();
        assertTrue(cb.allowRequest());
        cb.recordFailure();
        assertTrue(cb.isOpen());
        assertFalse(cb.allowRequest());
    }

    @Test
    void successResetsTheFailureCount() {
        CircuitBreaker cb = new CircuitBreaker(3, Duration.ofSeconds(60), new TestClock(NOW));
        cb.recordFailure();
        cb.recordFailure();
        cb.recordSuccess();
        cb.recordFailure();
        cb.recordFailure();
        assertTrue(cb.allowRequest());
    }

    @Test
    void halfOpenTrialClosesOnSuccessAndReopensOnFailure() {
        TestClock clock = new TestClock(NOW);
        CircuitBreaker cb = new CircuitBreaker(1, Duration.ofSeconds(60), clock);
        cb.recordFailure();
        assertFalse(cb.allowRequest());

        clock.advance(Duration.ofSeconds(61));
        assertTrue(cb.allowRequest());                  // trial request
        cb.recordFailure();                             // trial fails: open again at once
        assertFalse(cb.allowRequest());

        clock.advance(Duration.ofSeconds(61));
        assertTrue(cb.allowRequest());
        cb.recordSuccess();
        assertFalse(cb.isOpen());
        assertTrue(cb.allowRequest());
    }
}
