package com.ridex.onboarding.domain;

import java.util.EnumSet;
import java.util.Set;

public class DefaultDocumentRequirementPolicy implements DocumentRequirementPolicy {
    @Override
    public Set<DocumentType> requiredFor(Set<VehicleType> vehicleTypes, String city) {
        Set<DocumentType> required = EnumSet.of(DocumentType.DRIVING_LICENCE, DocumentType.ID_PROOF,
                DocumentType.PROFILE_PHOTO, DocumentType.VEHICLE_RC, DocumentType.INSURANCE);
        // Commercial passenger vehicles need a permit. City-specific rules would plug in here.
        if (vehicleTypes.contains(VehicleType.AUTO) || vehicleTypes.contains(VehicleType.CAB)) {
            required.add(DocumentType.PERMIT);
        }
        return required;
    }
}
