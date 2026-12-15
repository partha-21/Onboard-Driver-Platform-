package com.ridex.onboarding.application.ai;

import com.ridex.onboarding.domain.OnboardingStatus;

import java.util.List;
import java.util.UUID;

/** What an admin sees before deciding. generatedBy is "rules" or "ai" so the source is never hidden. */
public record ReviewBrief(UUID driverId, OnboardingStatus status, RiskAssessment risk, List<String> checklist,
                          String summary, String generatedBy, String disclaimer) { }
