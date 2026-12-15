package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.CheckOutcome;
import com.ridex.onboarding.domain.DocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.DocumentValidator;
import com.ridex.onboarding.domain.DomainEvent;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.OperationNotAllowedException;
import com.ridex.onboarding.domain.StatusHistoryEntry;
import com.ridex.onboarding.domain.ValidationException;
import com.ridex.onboarding.domain.VehicleType;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Application service: orchestrates use cases. No framework annotations, so it is
 * unit-testable with plain fakes. Transaction/retry concerns belong to the adapters.
 */
public class OnboardingService {
    private static final System.Logger LOG = System.getLogger(OnboardingService.class.getName());
    static final String SYSTEM = "SYSTEM";

    private final DriverRepository repository;
    private final BackgroundCheckPort backgroundCheck;
    private final EventPublisher events;
    private final DocumentRequirementPolicy policy;
    private final List<DocumentValidator> documentValidators;
    private final Clock clock;

    public OnboardingService(DriverRepository repository, BackgroundCheckPort backgroundCheck,
                             EventPublisher events, DocumentRequirementPolicy policy,
                             List<DocumentValidator> documentValidators, Clock clock) {
        this.repository = repository;
        this.backgroundCheck = backgroundCheck;
        this.events = events;
        this.policy = policy;
        this.documentValidators = List.copyOf(documentValidators);
        this.clock = clock;
    }

    // ------------------------------------------------------------ driver use cases

    public OnboardingSummary register(String phone, String email) {
        Driver driver = Driver.register(UUID.randomUUID(), phone, email, now());
        if (repository.existsByPhone(driver.phone())) {
            throw new ConflictException("A driver with this phone number is already registered");
        }
        if (repository.existsByEmail(driver.email())) {
            throw new ConflictException("A driver with this email is already registered");
        }
        return summarize(persist(driver));
    }

    public OnboardingSummary completeProfile(UUID driverId, String fullName, String city,
                                             String licenceNumber, LocalDate licenceExpiry) {
        Driver driver = load(driverId);
        driver.completeProfile(fullName, city, licenceNumber, licenceExpiry, today(), now());
        return summarize(persist(driver));
    }

    public OnboardingSummary uploadDocument(UUID driverId, DocumentType type, String fileRef, LocalDate expiryDate) {
        if (type == null) throw new ValidationException("document type is required");
        // Existence and state come first: 404 / 409 must win over payload validation (422).
        Driver driver = load(driverId);
        if (!driver.acceptsDocuments()) {
            throw new OperationNotAllowedException("addDocument", driver.status());
        }
        List<String> errors = new ArrayList<>();
        for (DocumentValidator validator : documentValidators) {
            if (validator.supports(type)) errors.addAll(validator.validate(type, fileRef, expiryDate, today()));
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);

        driver.addDocument(type, fileRef, expiryDate, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary addVehicle(UUID driverId, VehicleType type, String registrationNumber, String model) {
        Driver driver = load(driverId);
        var vehicle = driver.addVehicle(type, registrationNumber, model);
        if (repository.vehicleRegistrationInUse(vehicle.registrationNumber())) {
            throw new ConflictException("Vehicle " + vehicle.registrationNumber() + " is registered to another driver");
        }
        return summarize(persist(driver));
    }

    /**
     * Submit + automated verification in one atomic save. The third-party result never
     * auto-rejects a driver: a flag or an outage both route to a human reviewer.
     */
    public OnboardingSummary submit(UUID driverId) {
        Driver driver = load(driverId);
        driver.submit(policy, today(), now());

        BackgroundCheckResult result = runBackgroundCheck(driver);
        driver.recordBackgroundCheck(CheckOutcome.valueOf(result.outcome().name()), result.detail());
        switch (result.outcome()) {
            case CLEAR -> driver.startReview(SYSTEM, "Automated checks passed", now());
            case FLAGGED -> driver.startReview(SYSTEM,
                    "Background check flagged: " + result.detail() + " - needs careful manual review", now());
            case UNAVAILABLE -> driver.startReview(SYSTEM,
                    "Background check unavailable (" + result.detail() + ") - routed to manual review", now());
        }
        return summarize(persist(driver));
    }

    public OnboardingSummary getSummary(UUID driverId) {
        return summarize(load(driverId));
    }

    // ------------------------------------------------------------ admin use cases

    public List<OnboardingSummary> listByStatus(OnboardingStatus status) {
        return repository.findByStatus(status).stream().map(this::summarize).toList();
    }

    public List<OnboardingSummary> listAll() {
        return repository.findAll().stream().map(this::summarize).toList();
    }

    public OnboardingSummary approve(UUID driverId, String adminId) {
        Driver driver = load(driverId);
        driver.approve(adminId, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary reject(UUID driverId, String adminId, String reason, Set<DocumentType> documents) {
        Driver driver = load(driverId);
        driver.reject(adminId, reason, documents, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary requestMoreInfo(UUID driverId, String adminId, String note, Set<DocumentType> documents) {
        Driver driver = load(driverId);
        driver.requestMoreInfo(adminId, note, documents, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary activate(UUID driverId, String adminId) {
        Driver driver = load(driverId);
        driver.activate(adminId, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary suspend(UUID driverId, String adminId, String reason) {
        Driver driver = load(driverId);
        driver.suspend(adminId, reason, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary reinstate(UUID driverId, String adminId) {
        Driver driver = load(driverId);
        driver.reinstate(adminId, now());
        return summarize(persist(driver));
    }

    public OnboardingSummary deactivate(UUID driverId, String adminId, String reason) {
        Driver driver = load(driverId);
        driver.deactivate(adminId, reason, now());
        return summarize(persist(driver));
    }

    // ------------------------------------------------------------ helpers

    private BackgroundCheckResult runBackgroundCheck(Driver driver) {
        try {
            BackgroundCheckResult result = backgroundCheck.check(driver.licenceNumber(), driver.fullName());
            return result == null ? BackgroundCheckResult.unavailable("no response") : result;
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.WARNING, "Background check failed for driver " + driver.id(), ex);
            return BackgroundCheckResult.unavailable("vendor error");
        }
    }

    private Driver load(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Driver " + id + " not found"));
    }

    private Driver persist(Driver driver) {
        List<DomainEvent> raised = driver.pullEvents();
        repository.save(driver);               // throws before anything is published
        raised.forEach(events::publish);
        return driver;
    }

    private OnboardingSummary summarize(Driver d) {
        OnboardingStatus status = d.status();
        List<String> outstanding = status.isEditable() ? d.missingRequirements(policy, today()) : List.of();
        List<StatusHistoryEntry> history = d.history();
        StatusHistoryEntry last = history.get(history.size() - 1);
        String latestReason = (status == OnboardingStatus.REJECTED || status == OnboardingStatus.MORE_INFO_REQUIRED
                || status == OnboardingStatus.SUSPENDED || status == OnboardingStatus.DEACTIVATED)
                ? last.reason() : null;
        return new OnboardingSummary(d.id(), status, d.fullName(), d.city(), d.maskedLicenceNumber(),
                d.documents(), d.vehicles(), outstanding, nextSteps(status, outstanding), alerts(d), latestReason, history);
    }

    /** Expiry warnings are only relevant once the driver has been approved. */
    private List<String> alerts(Driver d) {
        OnboardingStatus s = d.status();
        if (s != OnboardingStatus.APPROVED && s != OnboardingStatus.ACTIVE && s != OnboardingStatus.SUSPENDED) {
            return List.of();
        }
        return d.expiryAlerts(today(), 30).stream().map(a -> a.describe()).toList();
    }

    private static List<String> nextSteps(OnboardingStatus status, List<String> outstanding) {
        return switch (status) {
            case REGISTERED -> List.of("Complete your profile");
            case PROFILE_COMPLETED, MORE_INFO_REQUIRED, REJECTED -> outstanding.isEmpty()
                    ? List.of("Submit your application")
                    : List.of("Fix the outstanding items, then submit your application");
            case DOCUMENTS_SUBMITTED -> List.of("Automated verification in progress");
            case UNDER_REVIEW -> List.of("Waiting for admin review");
            case APPROVED -> List.of("Waiting for activation");
            case ACTIVE -> List.of("You can receive rides");
            case SUSPENDED -> List.of("Account suspended - contact support");
            case DEACTIVATED -> List.of("Account deactivated");
        };
    }

    private Instant now() { return clock.instant(); }

    private LocalDate today() { return LocalDate.now(clock); }
}
