package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.OnboardingStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Onboarding funnel snapshot for ops. Rates are percentages (0-100); averages are null when there is no data yet.
 */
public record FunnelReport(int totalDrivers, Map<OnboardingStatus, Integer> byStatus,
                           double activationRatePercent, double resubmissionRatePercent,
                           Double averageHoursToDecision, List<UUID> stuckUnderReview) { }
