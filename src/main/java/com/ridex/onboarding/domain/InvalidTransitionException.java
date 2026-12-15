package com.ridex.onboarding.domain;

public class InvalidTransitionException extends DomainException {
    public InvalidTransitionException(OnboardingStatus from, OnboardingStatus to) {
        super("Illegal transition " + from + " -> " + to);
    }
}
