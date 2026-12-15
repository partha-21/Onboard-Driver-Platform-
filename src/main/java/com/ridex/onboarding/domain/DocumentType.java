package com.ridex.onboarding.domain;

public enum DocumentType {
    DRIVING_LICENCE(true),
    VEHICLE_RC(true),
    INSURANCE(true),
    PERMIT(true),
    ID_PROOF(false),
    PROFILE_PHOTO(false);

    private final boolean requiresExpiry;

    DocumentType(boolean requiresExpiry) {
        this.requiresExpiry = requiresExpiry;
    }

    public boolean requiresExpiry() {
        return requiresExpiry;
    }
}
