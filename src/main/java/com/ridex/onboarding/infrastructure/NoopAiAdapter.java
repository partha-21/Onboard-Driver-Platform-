package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ai.AiAssistantPort;

import java.util.Optional;

/** Default: AI off. Callers use their deterministic rule-based output. */
public class NoopAiAdapter implements AiAssistantPort {
    @Override
    public Optional<String> complete(String systemInstruction, String userContent) {
        return Optional.empty();
    }
}
