package com.ridex.onboarding.support;

import com.ridex.onboarding.application.BackgroundCheckResult;
import com.ridex.onboarding.application.OnboardingService;
import com.ridex.onboarding.domain.DefaultDocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.DomainEvent;
import com.ridex.onboarding.domain.ExpiryDocumentValidator;
import com.ridex.onboarding.domain.FileRefDocumentValidator;
import com.ridex.onboarding.domain.VehicleType;
import com.ridex.onboarding.infrastructure.InMemoryDriverRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.ridex.onboarding.support.TestData.LICENCE;
import static com.ridex.onboarding.support.TestData.NOW;
import static com.ridex.onboarding.support.TestData.TODAY;

/** A fully wired application (in-memory) with a movable clock, for service-level tests. */
public class TestApp {
    public final TestClock clock = new TestClock(NOW);
    public final InMemoryDriverRepository repo;
    public final List<DomainEvent> events = new ArrayList<>();
    public final OnboardingService service;

    public TestApp() {
        this(new InMemoryDriverRepository());
    }

    public TestApp(InMemoryDriverRepository repo) {
        this.repo = repo;
        this.service = new OnboardingService(repo, (licence, name) -> BackgroundCheckResult.clear(), events::add,
                new DefaultDocumentRequirementPolicy(),
                List.of(new FileRefDocumentValidator(), new ExpiryDocumentValidator()), clock);
    }

    /** Registers a bike driver with a complete application (not yet submitted). */
    public UUID completeApplication(String phone, String email, String registration, LocalDate insuranceExpiry) {
        UUID id = service.register(phone, email).driverId();
        service.completeProfile(id, "Arun Kumar", "Coimbatore", LICENCE, TODAY.plusYears(3));
        for (DocumentType t : new DocumentType[]{DocumentType.DRIVING_LICENCE, DocumentType.VEHICLE_RC,
                DocumentType.INSURANCE, DocumentType.ID_PROOF, DocumentType.PROFILE_PHOTO}) {
            LocalDate expiry = t == DocumentType.INSURANCE ? insuranceExpiry
                    : t.requiresExpiry() ? TODAY.plusYears(1) : null;
            service.uploadDocument(id, t, "files/" + t, expiry);
        }
        service.addVehicle(id, VehicleType.BIKE, registration, "Honda Shine");
        return id;
    }

    public UUID underReviewDriver(String phone, String email, String registration) {
        UUID id = completeApplication(phone, email, registration, TODAY.plusYears(1));
        service.submit(id);
        return id;
    }

    public UUID activeDriver(String phone, String email, String registration, LocalDate insuranceExpiry) {
        UUID id = completeApplication(phone, email, registration, insuranceExpiry);
        service.submit(id);
        service.approve(id, "admin-1");
        service.activate(id, "admin-1");
        return id;
    }
}
