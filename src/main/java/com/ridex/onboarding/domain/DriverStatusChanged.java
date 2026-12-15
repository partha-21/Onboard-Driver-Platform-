package com.ridex.onboarding.domain;

import java.time.Instant;
import java.util.UUID;

public record DriverStatusChanged(UUID driverId, OnboardingStatus from, OnboardingStatus to,
                                  String actor, String reason, Instant occurredAt) implements DomainEvent { }
