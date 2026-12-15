package com.ridex.onboarding.application;

public record BackgroundCheckResult(Outcome outcome, String detail) {
    public enum Outcome { CLEAR, FLAGGED, UNAVAILABLE }

    public static BackgroundCheckResult clear() { return new BackgroundCheckResult(Outcome.CLEAR, "clear"); }
    public static BackgroundCheckResult flagged(String detail) { return new BackgroundCheckResult(Outcome.FLAGGED, detail); }
    public static BackgroundCheckResult unavailable(String detail) { return new BackgroundCheckResult(Outcome.UNAVAILABLE, detail); }
}
