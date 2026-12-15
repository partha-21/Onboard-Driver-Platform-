package com.ridex.onboarding.domain;

import java.util.Set;

/** Strategy: which documents a driver must provide. Swap per city / vehicle mix without touching Driver. */
public interface DocumentRequirementPolicy {
    Set<DocumentType> requiredFor(Set<VehicleType> vehicleTypes, String city);
}
