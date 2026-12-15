package com.ridex.onboarding.application.ai;

import java.util.Optional;

/**
 * Port to a text-generation model. Returns empty when AI is disabled, unavailable or fails,
 * and callers always have a deterministic fallback, so AI is an enhancement and never a dependency.
 */
public interface AiAssistantPort {
    Optional<String> complete(String systemInstruction, String userContent);
}
