package com.ridex.onboarding.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.ridex.onboarding.domain.OnboardingStatus.*;

/**
 * Aggregate root for a driver's onboarding application.
 * Pure Java: no framework imports. Every state change goes through {@link #transition}.
 */
public class Driver {

    private final UUID id;
    private final String phone;
    private final String email;
    private final Instant createdAt;
    private String fullName;
    private String city;
    private String licenceNumber;
    private LocalDate licenceExpiry;
    private OnboardingStatus status;
    private CheckOutcome checkOutcome;
    private String checkDetail;
    private final List<Document> documents = new ArrayList<>();
    private final List<Vehicle> vehicles = new ArrayList<>();
    private final List<StatusHistoryEntry> history = new ArrayList<>();
    private final List<DomainEvent> pendingEvents = new ArrayList<>();
    private long version;

    private Driver(UUID id, String phone, String email, Instant createdAt) {
        this.id = id;
        this.phone = phone;
        this.email = email;
        this.createdAt = createdAt;
    }

    /** Snapshot copy (used by repositories so callers never share mutable state). */
    private Driver(Driver o) {
        this(o.id, o.phone, o.email, o.createdAt);
        this.fullName = o.fullName;
        this.city = o.city;
        this.licenceNumber = o.licenceNumber;
        this.licenceExpiry = o.licenceExpiry;
        this.status = o.status;
        this.checkOutcome = o.checkOutcome;
        this.checkDetail = o.checkDetail;
        this.documents.addAll(o.documents);
        this.vehicles.addAll(o.vehicles);
        this.history.addAll(o.history);
        this.version = o.version;
    }

    public Driver copy() {
        return new Driver(this);
    }

    /** Rebuilds an aggregate from persisted state (no events, no validation: the data was valid when saved). */
    public static Driver rehydrate(UUID id, String phone, String email, Instant createdAt, String fullName,
                                   String city, String licenceNumber, LocalDate licenceExpiry,
                                   OnboardingStatus status, CheckOutcome checkOutcome, String checkDetail,
                                   List<Document> documents, List<Vehicle> vehicles,
                                   List<StatusHistoryEntry> history, long version) {
        Driver d = new Driver(id, phone, email, createdAt);
        d.fullName = fullName;
        d.city = city;
        d.licenceNumber = licenceNumber;
        d.licenceExpiry = licenceExpiry;
        d.status = status;
        d.checkOutcome = checkOutcome;
        d.checkDetail = checkDetail;
        d.documents.addAll(documents);
        d.vehicles.addAll(vehicles);
        d.history.addAll(history);
        d.version = version;
        return d;
    }

    // ---------------------------------------------------------------- creation

    public static Driver register(UUID id, String phone, String email, Instant now) {
        List<String> errors = new ArrayList<>();
        String normalizedPhone = Validators.normalizePhone(phone);
        if (!Validators.isValidPhone(normalizedPhone)) {
            errors.add("phone must be a valid 10-digit Indian mobile number");
        }
        String normalizedEmail = email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
        if (!Validators.isValidEmail(normalizedEmail) || normalizedEmail.length() > 254) {
            errors.add("email is invalid");
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);

        Driver driver = new Driver(id, normalizedPhone, normalizedEmail, now);
        driver.status = REGISTERED;
        driver.record(null, REGISTERED, "driver", "Registered", now);
        return driver;
    }

    // ---------------------------------------------------------------- driver actions

    public void completeProfile(String fullName, String city, String licenceNumber,
                                LocalDate licenceExpiry, LocalDate today, Instant now) {
        if (status != REGISTERED && !status.isEditable()) {
            throw new OperationNotAllowedException("completeProfile", status);
        }
        List<String> errors = new ArrayList<>();
        if (fullName == null || fullName.isBlank() || fullName.trim().length() < 2) {
            errors.add("fullName is required");
        } else if (fullName.trim().length() > 100) {
            errors.add("fullName must be at most 100 characters");
        }
        if (city == null || city.isBlank()) {
            errors.add("city is required");
        } else if (city.trim().length() > 100) {
            errors.add("city must be at most 100 characters");
        }
        String normalizedLicence = Validators.normalizeCode(licenceNumber);
        if (!Validators.isValidLicence(normalizedLicence)) {
            errors.add("licenceNumber must be 2 letters followed by 13 digits");
        }
        if (licenceExpiry == null || !licenceExpiry.isAfter(today)) {
            errors.add("licenceExpiry must be a future date");
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);

        this.fullName = fullName.trim();
        this.city = city.trim();
        this.licenceNumber = normalizedLicence;
        this.licenceExpiry = licenceExpiry;
        if (status == REGISTERED) {
            transition(PROFILE_COMPLETED, "driver", "Profile completed", now);
        }
    }

    /** Documents can be (re)uploaded while the application is editable, and by live drivers renewing expiring ones. */
    public boolean acceptsDocuments() {
        return status.isEditable() || status == ACTIVE || status == SUSPENDED;
    }

    public Document addDocument(DocumentType type, String fileRef, LocalDate expiryDate, Instant now) {
        if (!acceptsDocuments()) throw new OperationNotAllowedException("addDocument", status);
        if (type == null) throw new ValidationException("document type is required");
        if (fileRef == null || fileRef.isBlank()) {
            throw new ValidationException(type + ": file reference is required");
        }
        int nextVersion = 1;
        for (int i = 0; i < documents.size(); i++) {
            Document existing = documents.get(i);
            if (existing.type() == type && existing.isActive()) {
                nextVersion = existing.version() + 1;
                documents.set(i, existing.withStatus(DocumentStatus.SUPERSEDED));
            }
        }
        Document document = new Document(UUID.randomUUID(), type, fileRef, expiryDate,
                nextVersion, DocumentStatus.PENDING, now);
        documents.add(document);
        return document;
    }

    public Vehicle addVehicle(VehicleType type, String registrationNumber, String model) {
        requireEditable("addVehicle");
        String normalized = Validators.normalizeCode(registrationNumber);
        if (type == null) throw new ValidationException("vehicle type is required");
        if (!Validators.isValidRegistration(normalized)) {
            throw new ValidationException("registrationNumber format is invalid (expected e.g. TN38AB1234)");
        }
        if (vehicles.stream().anyMatch(v -> v.registrationNumber().equals(normalized))) {
            throw new ValidationException("vehicle " + normalized + " is already added");
        }
        String trimmedModel = model == null ? null : model.trim();
        if (trimmedModel != null && trimmedModel.length() > 100) {
            throw new ValidationException("model must be at most 100 characters");
        }
        Vehicle vehicle = new Vehicle(UUID.randomUUID(), type, normalized, trimmedModel);
        vehicles.add(vehicle);
        return vehicle;
    }

    /** Records the automated check result so reviewers (and the risk assessor) can see it. */
    public void recordBackgroundCheck(CheckOutcome outcome, String detail) {
        this.checkOutcome = outcome;
        this.checkDetail = detail == null ? null : (detail.length() > 300 ? detail.substring(0, 300) : detail);
    }

    /** Licence and documents that are expired or expire within the given number of days, soonest first. */
    public List<ExpiryAlert> expiryAlerts(LocalDate today, int withinDays) {
        List<ExpiryAlert> alerts = new ArrayList<>();
        if (licenceExpiry != null) {
            long days = ChronoUnit.DAYS.between(today, licenceExpiry);
            if (days <= withinDays) alerts.add(new ExpiryAlert("LICENCE_NUMBER_VALIDITY", licenceExpiry, days));
        }
        for (Document doc : latestDocuments().values()) {
            if (doc.expiryDate() == null || doc.status() == DocumentStatus.REJECTED) continue;
            long days = ChronoUnit.DAYS.between(today, doc.expiryDate());
            if (days <= withinDays) alerts.add(new ExpiryAlert(doc.type().name(), doc.expiryDate(), days));
        }
        alerts.sort(java.util.Comparator.comparingLong(ExpiryAlert::daysLeft));
        return alerts;
    }

    /** Everything that still blocks submission; empty list means ready. */
    public List<String> missingRequirements(DocumentRequirementPolicy policy, LocalDate today) {
        List<String> issues = new ArrayList<>();
        if (licenceNumber == null) {
            issues.add("Driving licence details are missing");
        } else if (!licenceExpiry.isAfter(today)) {
            issues.add("Driving licence has expired");
        }
        if (vehicles.isEmpty()) issues.add("Register at least one vehicle");

        Set<VehicleType> vehicleTypes = EnumSet.noneOf(VehicleType.class);
        vehicles.forEach(v -> vehicleTypes.add(v.type()));
        Map<DocumentType, Document> latest = latestDocuments();
        Set<DocumentType> required = policy.requiredFor(vehicleTypes, city);
        for (DocumentType type : required) {
            Document doc = latest.get(type);
            if (doc == null) {
                issues.add("Document missing: " + type);
            } else if (doc.status() == DocumentStatus.REJECTED) {
                issues.add("Document rejected, upload a new version: " + type);
            } else if (type.requiresExpiry()
                    && (doc.expiryDate() == null || !doc.expiryDate().isAfter(today))) {
                issues.add("Document expired: " + type);
            }
        }
        // A rejected document blocks resubmission even if the policy does not require it.
        for (Document doc : latest.values()) {
            if (doc.status() == DocumentStatus.REJECTED && !required.contains(doc.type())) {
                issues.add("Document rejected, upload a new version: " + doc.type());
            }
        }
        return issues;
    }

    public void submit(DocumentRequirementPolicy policy, LocalDate today, Instant now) {
        if (!status.canTransitionTo(DOCUMENTS_SUBMITTED)) {
            throw new InvalidTransitionException(status, DOCUMENTS_SUBMITTED);
        }
        List<String> issues = missingRequirements(policy, today);
        if (!issues.isEmpty()) throw new ValidationException(issues);
        transition(DOCUMENTS_SUBMITTED, "driver", "Application submitted", now);
    }

    // ---------------------------------------------------------------- system / admin actions

    public void startReview(String actor, String reason, Instant now) {
        transition(UNDER_REVIEW, actor, reason, now);
    }

    public void approve(String actor, Instant now) {
        transition(APPROVED, actor, "Approved after manual review", now);
        verifyPendingDocuments();
    }

    public void reject(String actor, String reason, Set<DocumentType> rejectedDocuments, Instant now) {
        requireReason(reason);
        Set<DocumentType> docs = rejectedDocuments == null ? Set.of() : rejectedDocuments;
        requireActiveDocuments(docs);
        transition(REJECTED, actor, reason, now);
        markDocuments(docs, DocumentStatus.REJECTED);
    }

    public void requestMoreInfo(String actor, String note, Set<DocumentType> documentsToFix, Instant now) {
        requireReason(note);
        Set<DocumentType> docs = documentsToFix == null ? Set.of() : documentsToFix;
        requireActiveDocuments(docs);
        transition(MORE_INFO_REQUIRED, actor, note, now);
        markDocuments(docs, DocumentStatus.REJECTED);
    }

    public void activate(String actor, Instant now) {
        transition(ACTIVE, actor, "Activated", now);
    }

    public void suspend(String actor, String reason, Instant now) {
        requireReason(reason);
        transition(SUSPENDED, actor, reason, now);
    }

    public void reinstate(String actor, Instant now) {
        if (status != SUSPENDED) throw new InvalidTransitionException(status, ACTIVE);
        transition(ACTIVE, actor, "Reinstated", now);
        verifyPendingDocuments();
    }

    public void deactivate(String actor, String reason, Instant now) {
        requireReason(reason);
        transition(DEACTIVATED, actor, reason, now);
    }

    // ---------------------------------------------------------------- internals

    private void transition(OnboardingStatus target, String actor, String reason, Instant now) {
        if (actor == null || actor.isBlank()) throw new ValidationException("actor is required");
        if (actor.length() > 100) throw new ValidationException("actor must be at most 100 characters");
        if (!status.canTransitionTo(target)) throw new InvalidTransitionException(status, target);
        OnboardingStatus from = status;
        status = target;
        record(from, target, actor, reason, now);
    }

    private void record(OnboardingStatus from, OnboardingStatus to, String actor, String reason, Instant now) {
        history.add(new StatusHistoryEntry(from, to, actor, reason, now));
        pendingEvents.add(new DriverStatusChanged(id, from, to, actor, reason, now));
    }

    private void requireEditable(String operation) {
        if (!status.isEditable()) throw new OperationNotAllowedException(operation, status);
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw new ValidationException("reason is required");
    }

    private void requireActiveDocuments(Set<DocumentType> types) {
        Map<DocumentType, Document> latest = latestDocuments();
        for (DocumentType type : types) {
            if (!latest.containsKey(type)) {
                throw new ValidationException("no uploaded document of type " + type);
            }
        }
    }

    private void markDocuments(Set<DocumentType> types, DocumentStatus newStatus) {
        Map<DocumentType, Document> latest = latestDocuments();
        for (DocumentType type : types) {
            replace(latest.get(type), latest.get(type).withStatus(newStatus));
        }
    }

    private void verifyPendingDocuments() {
        latestDocuments().values().stream()
                .filter(d -> d.status() == DocumentStatus.PENDING)
                .forEach(d -> replace(d, d.withStatus(DocumentStatus.VERIFIED)));
    }

    private void replace(Document oldDoc, Document newDoc) {
        documents.set(documents.indexOf(oldDoc), newDoc);
    }

    public Map<DocumentType, Document> latestDocuments() {
        Map<DocumentType, Document> latest = new LinkedHashMap<>();
        for (Document d : documents) {
            if (d.isActive()) latest.put(d.type(), d);
        }
        return latest;
    }

    /** Returns and clears events raised since the last call. */
    public List<DomainEvent> pullEvents() {
        List<DomainEvent> events = new ArrayList<>(pendingEvents);
        pendingEvents.clear();
        return events;
    }

    /** Called by repositories only, after a successful optimistic-locked save. */
    public void assignVersion(long newVersion) {
        this.version = newVersion;
    }

    // ---------------------------------------------------------------- accessors

    public UUID id() { return id; }
    public String phone() { return phone; }
    public String email() { return email; }
    public Instant createdAt() { return createdAt; }
    public String fullName() { return fullName; }
    public String city() { return city; }
    public String licenceNumber() { return licenceNumber; }
    public String maskedLicenceNumber() { return Validators.mask(licenceNumber); }
    public LocalDate licenceExpiry() { return licenceExpiry; }
    public OnboardingStatus status() { return status; }
    public CheckOutcome checkOutcome() { return checkOutcome; }
    public String checkDetail() { return checkDetail; }
    public long version() { return version; }
    public List<Document> documents() { return Collections.unmodifiableList(documents); }
    public List<Vehicle> vehicles() { return Collections.unmodifiableList(vehicles); }
    public List<StatusHistoryEntry> history() { return Collections.unmodifiableList(history); }
}
