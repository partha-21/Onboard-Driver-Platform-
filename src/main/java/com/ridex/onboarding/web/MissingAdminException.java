package com.ridex.onboarding.web;

public class MissingAdminException extends RuntimeException {
    public MissingAdminException() {
        super("X-Admin-Id header must not be blank");
    }
}
