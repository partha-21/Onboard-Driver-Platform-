package com.ridex.onboarding.application.ai;

import java.util.List;

public record AssistantAnswer(String answer, String generatedBy, List<String> suggestedQuestions) { }
