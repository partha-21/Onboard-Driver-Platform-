package com.ridex.onboarding.application;

import java.util.UUID;

/** Port: SMS / email / push sit behind this. */
public interface NotificationPort {
    void notifyDriver(UUID driverId, String phone, String message);
}
