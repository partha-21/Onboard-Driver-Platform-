package com.ridex.onboarding.domain;

import java.time.LocalDate;

/** An item (document or licence) that is expired or about to expire. daysLeft is negative once expired. */
public record ExpiryAlert(String item, LocalDate expiry, long daysLeft) {

    public boolean isExpired() {
        return daysLeft < 0;
    }

    public String describe() {
        if (daysLeft < 0) return item + " expired " + (-daysLeft) + " day(s) ago";
        if (daysLeft == 0) return item + " expires today";
        return item + " expires in " + daysLeft + " day(s)";
    }
}
