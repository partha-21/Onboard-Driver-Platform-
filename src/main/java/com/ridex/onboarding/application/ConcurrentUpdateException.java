package com.ridex.onboarding.application;

public class ConcurrentUpdateException extends ConflictException {
    public ConcurrentUpdateException(String message) {
        super(message);
    }
}
