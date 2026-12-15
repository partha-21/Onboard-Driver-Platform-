package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.Document;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.StatusHistoryEntry;
import com.ridex.onboarding.domain.Vehicle;

import java.util.List;
import java.util.UUID;

/** Read model returned to the API: what the driver (or admin) needs to see. */
public record OnboardingSummary(UUID driverId, OnboardingStatus status, String fullName, String city,
                                String maskedLicenceNumber, List<Document> documents, List<Vehicle> vehicles,
                                List<String> outstandingItems, List<String> nextSteps, List<String> alerts,
                                String latestReason, List<StatusHistoryEntry> history) { }
