package com.ridex.onboarding.application;

/** Port to a third-party verification vendor. Adapters own timeouts and retries. */
public interface BackgroundCheckPort {
    BackgroundCheckResult check(String licenceNumber, String fullName);
}
