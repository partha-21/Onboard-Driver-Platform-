package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.StatusNotifier;
import com.ridex.onboarding.domain.DriverStatusChanged;
import org.springframework.context.event.EventListener;

/** Notification failures must never fail the business operation that already committed. */
public class StatusNotificationListener {
    private static final System.Logger LOG = System.getLogger(StatusNotificationListener.class.getName());
    private final StatusNotifier notifier;

    public StatusNotificationListener(StatusNotifier notifier) {
        this.notifier = notifier;
    }

    @EventListener
    public void on(DriverStatusChanged event) {
        try {
            notifier.onStatusChanged(event);
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.WARNING, "Notification failed for driver " + event.driverId(), ex);
        }
    }
}
