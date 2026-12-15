package com.ridex.onboarding.domain;

import java.time.Instant;
import java.util.UUID;

public interface DomainEvent {
    UUID driverId();
    Instant occurredAt();
}
