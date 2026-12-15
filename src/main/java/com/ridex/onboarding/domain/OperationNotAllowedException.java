package com.ridex.onboarding.domain;

public class OperationNotAllowedException extends DomainException {
    public OperationNotAllowedException(String operation, OnboardingStatus status) {
        super("Operation '" + operation + "' is not allowed while application is " + status);
    }
}
