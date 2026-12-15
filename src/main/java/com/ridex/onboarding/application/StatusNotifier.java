package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.DriverStatusChanged;
import com.ridex.onboarding.domain.OnboardingStatus;

/** Turns status-change events into driver notifications. */
public class StatusNotifier {
    private final DriverRepository repository;
    private final NotificationPort notifications;

    public StatusNotifier(DriverRepository repository, NotificationPort notifications) {
        this.repository = repository;
        this.notifications = notifications;
    }

    public void onStatusChanged(DriverStatusChanged event) {
        String message = messageFor(event.to(), event.reason());
        if (message == null) return;
        repository.findById(event.driverId())
                .ifPresent(d -> notifications.notifyDriver(d.id(), d.phone(), message));
    }

    static String messageFor(OnboardingStatus to, String reason) {
        return switch (to) {
            case UNDER_REVIEW -> "Your documents are under review.";
            case MORE_INFO_REQUIRED -> "We need more information: " + reason;
            case REJECTED -> "Your application was rejected: " + reason;
            case APPROVED -> "Congratulations! Your application is approved.";
            case ACTIVE -> "You are now active and can start receiving rides.";
            case SUSPENDED -> "Your account has been suspended: " + reason;
            case DEACTIVATED -> "Your account has been deactivated.";
            default -> null;
        };
    }
}
