package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.NotificationPort;

import java.util.UUID;

/** Stand-in for SMS/email/push: writes to the log, masking the phone number. */
public class LoggingNotificationAdapter implements NotificationPort {
    private static final System.Logger LOG = System.getLogger(LoggingNotificationAdapter.class.getName());

    @Override
    public void notifyDriver(UUID driverId, String phone, String message) {
        String masked = phone == null || phone.length() < 4 ? "****" : "******" + phone.substring(phone.length() - 4);
        LOG.log(System.Logger.Level.INFO, "NOTIFY driver={0} phone={1}: {2}", driverId, masked, message);
    }
}
