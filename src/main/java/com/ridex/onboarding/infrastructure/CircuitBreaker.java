package com.ridex.onboarding.infrastructure;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Minimal circuit breaker for flaky third-party calls. After N consecutive failures it opens and
 * short-circuits calls for a cool-down, then lets one trial request through (half-open).
 */
public class CircuitBreaker {
    private enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final Duration openFor;
    private final Clock clock;
    private State state = State.CLOSED;
    private int consecutiveFailures;
    private Instant openUntil = Instant.MIN;

    public CircuitBreaker(int failureThreshold, Duration openFor, Clock clock) {
        this.failureThreshold = failureThreshold;
        this.openFor = openFor;
        this.clock = clock;
    }

    public synchronized boolean allowRequest() {
        if (state == State.OPEN) {
            if (clock.instant().isBefore(openUntil)) return false;
            state = State.HALF_OPEN;
        }
        return true;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        state = State.CLOSED;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (state == State.HALF_OPEN || consecutiveFailures >= failureThreshold) {
            state = State.OPEN;
            openUntil = clock.instant().plus(openFor);
        }
    }

    public synchronized boolean isOpen() {
        return state == State.OPEN && clock.instant().isBefore(openUntil);
    }
}
