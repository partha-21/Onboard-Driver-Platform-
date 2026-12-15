package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.BackgroundCheckPort;
import com.ridex.onboarding.application.BackgroundCheckResult;

/**
 * Deterministic stand-in for a real vendor. Licence ending 0000 -> FLAGGED, 9999 -> UNAVAILABLE.
 * A real adapter would add an HTTP timeout, bounded retries and a circuit breaker.
 */
public class MockBackgroundCheckAdapter implements BackgroundCheckPort {
    @Override
    public BackgroundCheckResult check(String licenceNumber, String fullName) {
        if (licenceNumber == null) return BackgroundCheckResult.unavailable("no licence number");
        if (licenceNumber.endsWith("0000")) return BackgroundCheckResult.flagged("mock criminal-record hit");
        if (licenceNumber.endsWith("9999")) return BackgroundCheckResult.unavailable("mock vendor timeout");
        return BackgroundCheckResult.clear();
    }
}
