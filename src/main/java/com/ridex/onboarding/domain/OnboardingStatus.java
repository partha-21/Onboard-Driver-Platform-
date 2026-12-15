package com.ridex.onboarding.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Onboarding lifecycle. The transition table below is the ONLY place that decides
 * which moves are legal; the aggregate calls it for every state change.
 */
public enum OnboardingStatus {
    REGISTERED,
    PROFILE_COMPLETED,
    DOCUMENTS_SUBMITTED,
    UNDER_REVIEW,
    MORE_INFO_REQUIRED,
    REJECTED,
    APPROVED,
    ACTIVE,
    SUSPENDED,
    DEACTIVATED;

    public Set<OnboardingStatus> allowedNext() {
        return switch (this) {
            case REGISTERED -> EnumSet.of(PROFILE_COMPLETED);
            case PROFILE_COMPLETED -> EnumSet.of(DOCUMENTS_SUBMITTED);
            case DOCUMENTS_SUBMITTED -> EnumSet.of(UNDER_REVIEW);
            case UNDER_REVIEW -> EnumSet.of(APPROVED, REJECTED, MORE_INFO_REQUIRED);
            case MORE_INFO_REQUIRED, REJECTED -> EnumSet.of(DOCUMENTS_SUBMITTED);
            case APPROVED -> EnumSet.of(ACTIVE);
            case ACTIVE -> EnumSet.of(SUSPENDED, DEACTIVATED);
            case SUSPENDED -> EnumSet.of(ACTIVE, DEACTIVATED);
            case DEACTIVATED -> EnumSet.noneOf(OnboardingStatus.class);
        };
    }

    public boolean canTransitionTo(OnboardingStatus target) {
        return allowedNext().contains(target);
    }

    /** States in which the driver may still change profile, documents and vehicles. */
    public boolean isEditable() {
        return this == PROFILE_COMPLETED || this == MORE_INFO_REQUIRED || this == REJECTED;
    }
}
