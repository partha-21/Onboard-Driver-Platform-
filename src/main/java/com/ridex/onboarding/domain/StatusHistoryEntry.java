package com.ridex.onboarding.domain;

import java.time.Instant;

/** Audit record: who moved the application from one state to another, when and why. */
public record StatusHistoryEntry(OnboardingStatus from, OnboardingStatus to,
                                 String actor, String reason, Instant at) { }
