package com.ridex.onboarding.application.auth;

import java.time.Instant;
import java.util.UUID;

public record AuthResponse(
        String token,
        UUID accountId,
        String email,
        String fullName,
        String phone,
        AccountRole role,
        UUID driverId,
        Instant expiresAt
) { }
