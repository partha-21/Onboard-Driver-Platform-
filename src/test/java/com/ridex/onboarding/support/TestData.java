package com.ridex.onboarding.support;

import com.ridex.onboarding.domain.DefaultDocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.VehicleType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class TestData {
    public static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
    public static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    public static final String LICENCE = "TN0720110012345";
    public static final DocumentRequirementPolicy POLICY = new DefaultDocumentRequirementPolicy();

    private TestData() { }

    public static Driver registered() {
        return Driver.register(UUID.randomUUID(), "9876543210", "arun@example.com", NOW);
    }

    public static Driver profileCompleted() {
        Driver d = registered();
        d.completeProfile("Arun Kumar", "Coimbatore", LICENCE, TODAY.plusYears(3), TODAY, NOW);
        return d;
    }

    /** Bike driver with every required document and a vehicle: ready to submit. */
    public static Driver readyToSubmit() {
        Driver d = profileCompleted();
        for (DocumentType t : new DocumentType[]{DocumentType.DRIVING_LICENCE, DocumentType.VEHICLE_RC,
                DocumentType.INSURANCE, DocumentType.ID_PROOF, DocumentType.PROFILE_PHOTO}) {
            d.addDocument(t, "files/" + t, t.requiresExpiry() ? TODAY.plusYears(1) : null, NOW);
        }
        d.addVehicle(VehicleType.BIKE, "TN38AB1234", "Honda Shine");
        return d;
    }

    public static Driver underReview() {
        Driver d = readyToSubmit();
        d.submit(POLICY, TODAY, NOW);
        d.startReview("SYSTEM", "Automated checks passed", NOW);
        return d;
    }
}
