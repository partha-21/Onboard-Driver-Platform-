package com.ridex.onboarding.application.auth;

import java.time.Instant;
import java.util.UUID;

public record UserAccount(
        UUID id,
        String email,
        String fullName,
        String phone,
        AccountRole role,
        UUID driverId,
        String passwordHash,
        Instant createdAt
) { }
