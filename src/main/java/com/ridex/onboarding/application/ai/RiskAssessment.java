package com.ridex.onboarding.application.ai;

import java.util.List;

public record RiskAssessment(int score, RiskLevel level, Recommendation recommendation, List<RiskFactor> factors) { }
