package com.ridex.onboarding.application.auth;

import java.time.Instant;
import java.util.UUID;

public record AuthSession(String token, UUID accountId, Instant expiresAt, Instant createdAt) { }
