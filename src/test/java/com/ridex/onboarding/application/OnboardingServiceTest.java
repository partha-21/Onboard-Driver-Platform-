package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.DefaultDocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.DomainEvent;
import com.ridex.onboarding.domain.DriverStatusChanged;
import com.ridex.onboarding.domain.ExpiryDocumentValidator;
import com.ridex.onboarding.domain.FileRefDocumentValidator;
import com.ridex.onboarding.domain.InvalidTransitionException;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.ValidationException;
import com.ridex.onboarding.domain.VehicleType;
import com.ridex.onboarding.infrastructure.InMemoryDriverRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static com.ridex.onboarding.support.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

class OnboardingServiceTest {
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private InMemoryDriverRepository repo;
    private final List<DomainEvent> published = new ArrayList<>();
    private Supplier<BackgroundCheckResult> backgroundCheck;
    private OnboardingService service;

    @BeforeEach
    void setUp() {
        repo = new InMemoryDriverRepository();
        published.clear();
        backgroundCheck = BackgroundCheckResult::clear;
        service = new OnboardingService(repo, (licence, name) -> backgroundCheck.get(), published::add,
                new DefaultDocumentRequirementPolicy(),
                List.of(new FileRefDocumentValidator(), new ExpiryDocumentValidator()), clock);
    }

    private UUID registerWithCompleteApplication(String phone, String email, String regNo) {
        UUID id = service.register(phone, email).driverId();
        service.completeProfile(id, "Arun Kumar", "Coimbatore", LICENCE, TODAY.plusYears(3));
        for (DocumentType t : new DocumentType[]{DocumentType.DRIVING_LICENCE, DocumentType.VEHICLE_RC,
                DocumentType.INSURANCE, DocumentType.ID_PROOF, DocumentType.PROFILE_PHOTO}) {
            service.uploadDocument(id, t, "files/" + t, t.requiresExpiry() ? TODAY.plusYears(1) : null);
        }
        service.addVehicle(id, VehicleType.BIKE, regNo, "Honda Shine");
        return id;
    }

    private UUID readyDriver() {
        return registerWithCompleteApplication("9876543210", "arun@example.com", "TN38AB1234");
    }

    // ------------------------------------------------------------ registration

    @Test
    void registerRejectsDuplicatePhoneAndEmail() {
        service.register("9876543210", "a@example.com");
        assertThrows(ConflictException.class, () -> service.register("+91 98765 43210", "other@example.com"));
        assertThrows(ConflictException.class, () -> service.register("9123456780", "a@example.com"));
    }

    @Test
    void registerRejectsInvalidInput() {
        assertThrows(ValidationException.class, () -> service.register("123", "bad"));
    }

    @Test
    void unknownDriverIsReportedAsNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> service.getSummary(UUID.randomUUID()));
    }

    // ------------------------------------------------------------ submission & automated checks

    @Test
    void cleanBackgroundCheckMovesApplicationToUnderReview() {
        UUID id = readyDriver();
        OnboardingSummary summary = service.submit(id);
        assertEquals(OnboardingStatus.UNDER_REVIEW, summary.status());
        assertEquals("Waiting for admin review", summary.nextSteps().get(0));
    }

    @Test
    void flaggedBackgroundCheckIsNeverAutoRejectedAndIsNotedForReviewer() {
        backgroundCheck = () -> BackgroundCheckResult.flagged("record found");
        OnboardingSummary summary = service.submit(readyDriver());
        assertEquals(OnboardingStatus.UNDER_REVIEW, summary.status());
        String reason = summary.history().get(summary.history().size() - 1).reason();
        assertTrue(reason.contains("flagged"));
    }

    @Test
    void unavailableVendorFallsBackToManualReview() {
        backgroundCheck = () -> BackgroundCheckResult.unavailable("timeout");
        OnboardingSummary summary = service.submit(readyDriver());
        assertEquals(OnboardingStatus.UNDER_REVIEW, summary.status());
        assertTrue(summary.history().get(summary.history().size() - 1).reason().contains("unavailable"));
    }

    @Test
    void vendorExceptionFallsBackToManualReview() {
        backgroundCheck = () -> { throw new IllegalStateException("boom"); };
        assertEquals(OnboardingStatus.UNDER_REVIEW, service.submit(readyDriver()).status());
    }

    @Test
    void incompleteApplicationCannotBeSubmittedAndStaysEditable() {
        UUID id = service.register("9876543210", "a@example.com").driverId();
        service.completeProfile(id, "Arun", "Coimbatore", LICENCE, TODAY.plusYears(3));

        ValidationException ex = assertThrows(ValidationException.class, () -> service.submit(id));
        assertFalse(ex.errors().isEmpty());
        assertEquals(OnboardingStatus.PROFILE_COMPLETED, service.getSummary(id).status());
    }

    @Test
    void expiredDocumentIsRejectedAtUpload() {
        UUID id = service.register("9876543210", "a@example.com").driverId();
        service.completeProfile(id, "Arun", "Coimbatore", LICENCE, TODAY.plusYears(3));
        assertThrows(ValidationException.class,
                () -> service.uploadDocument(id, DocumentType.INSURANCE, "f", TODAY.minusDays(1)));
        assertThrows(ValidationException.class,
                () -> service.uploadDocument(id, DocumentType.INSURANCE, "f", null));
        assertThrows(ValidationException.class,
                () -> service.uploadDocument(id, DocumentType.ID_PROOF, " ", null));
    }

    @Test
    void sameVehicleCannotBeRegisteredByTwoDrivers() {
        registerWithCompleteApplication("9876543210", "a@example.com", "TN38AB1234");
        UUID other = service.register("9123456780", "b@example.com").driverId();
        service.completeProfile(other, "Bala", "Chennai", LICENCE, TODAY.plusYears(2));
        assertThrows(ConflictException.class,
                () -> service.addVehicle(other, VehicleType.BIKE, "TN38AB1234", null));
    }

    // ------------------------------------------------------------ admin flow

    @Test
    void endToEndHappyPathReachesActive() {
        UUID id = readyDriver();
        service.submit(id);
        service.approve(id, "admin-1");
        OnboardingSummary active = service.activate(id, "admin-1");

        assertEquals(OnboardingStatus.ACTIVE, active.status());
        assertEquals("You can receive rides", active.nextSteps().get(0));
    }

    @Test
    void doubleApprovalFailsAndPublishesNoExtraEvent() {
        UUID id = readyDriver();
        service.submit(id);
        service.approve(id, "admin-1");
        int before = published.size();

        assertThrows(InvalidTransitionException.class, () -> service.approve(id, "admin-2"));
        assertEquals(before, published.size());
    }

    @Test
    void rejectionShowsReasonAndWhatToFix() {
        UUID id = readyDriver();
        service.submit(id);
        OnboardingSummary rejected = service.reject(id, "admin-1", "Insurance unreadable", Set.of(DocumentType.INSURANCE));

        assertEquals(OnboardingStatus.REJECTED, rejected.status());
        assertEquals("Insurance unreadable", rejected.latestReason());
        assertEquals(List.of("Document rejected, upload a new version: INSURANCE"), rejected.outstandingItems());
    }

    @Test
    void rejectedDriverReuploadsAndGetsApprovedOnSecondPass() {
        UUID id = readyDriver();
        service.submit(id);
        service.reject(id, "admin-1", "Insurance unreadable", Set.of(DocumentType.INSURANCE));

        service.uploadDocument(id, DocumentType.INSURANCE, "files/insurance-v2", TODAY.plusYears(1));
        assertEquals(OnboardingStatus.UNDER_REVIEW, service.submit(id).status());
        assertEquals(OnboardingStatus.APPROVED, service.approve(id, "admin-2").status());
    }

    @Test
    void adminQueueListsOnlyApplicationsUnderReview() {
        UUID waiting = readyDriver();
        service.submit(waiting);
        service.register("9123456780", "b@example.com");

        List<OnboardingSummary> queue = service.listByStatus(OnboardingStatus.UNDER_REVIEW);
        assertEquals(1, queue.size());
        assertEquals(waiting, queue.get(0).driverId());
    }

    // ------------------------------------------------------------ status view & events

    @Test
    void statusViewTellsDriverWhatIsOutstanding() {
        UUID id = service.register("9876543210", "a@example.com").driverId();
        assertEquals("Complete your profile", service.getSummary(id).nextSteps().get(0));

        service.completeProfile(id, "Arun", "Coimbatore", LICENCE, TODAY.plusYears(3));
        OnboardingSummary summary = service.getSummary(id);
        assertEquals(6, summary.outstandingItems().size());
        assertEquals("Fix the outstanding items, then submit your application", summary.nextSteps().get(0));
    }

    @Test
    void summaryNeverExposesFullLicenceNumber() {
        UUID id = readyDriver();
        assertEquals("XXXXXXXXXXX2345", service.getSummary(id).maskedLicenceNumber());
    }

    @Test
    void oneEventIsPublishedPerStatusChange() {
        UUID id = readyDriver();
        service.submit(id);
        List<OnboardingStatus> targets = published.stream()
                .map(e -> ((DriverStatusChanged) e).to()).toList();
        assertEquals(List.of(OnboardingStatus.REGISTERED, OnboardingStatus.PROFILE_COMPLETED,
                OnboardingStatus.DOCUMENTS_SUBMITTED, OnboardingStatus.UNDER_REVIEW), targets);
    }

    @Test
    void notifierMessagesDriverOnApproval() {
        List<String> sent = new ArrayList<>();
        StatusNotifier notifier = new StatusNotifier(repo, (driverId, phone, message) -> sent.add(phone + "|" + message));
        UUID id = readyDriver();
        service.submit(id);
        service.approve(id, "admin-1");

        DriverStatusChanged approved = (DriverStatusChanged) published.get(published.size() - 1);
        notifier.onStatusChanged(approved);
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).startsWith("9876543210|Congratulations"));
    }

    @Test
    void notifierSkipsSilentTransitions() {
        List<String> sent = new ArrayList<>();
        StatusNotifier notifier = new StatusNotifier(repo, (driverId, phone, message) -> sent.add(message));
        UUID id = service.register("9876543210", "a@example.com").driverId();
        notifier.onStatusChanged((DriverStatusChanged) published.get(0));
        assertTrue(sent.isEmpty());
        assertNotNull(id);
    }

    // ------------------------------------------------------------ review-finding regressions

    @Test
    void uploadForUnknownDriverIsNotFoundEvenWithAnInvalidPayload() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.uploadDocument(UUID.randomUUID(), DocumentType.INSURANCE, " ", TODAY.minusDays(1)));
    }

    @Test
    void uploadWhileUnderReviewIsAStateConflictNotAValidationError() {
        UUID id = readyDriver();
        service.submit(id);
        assertThrows(com.ridex.onboarding.domain.OperationNotAllowedException.class,
                () -> service.uploadDocument(id, DocumentType.INSURANCE, " ", TODAY.minusDays(1)));
    }

    @Test
    void uploadWithoutATypeIsAValidationError() {
        UUID id = readyDriver();
        assertThrows(ValidationException.class, () -> service.uploadDocument(id, null, "f", null));
    }

    @Test
    void deactivationReasonIsVisibleInTheSummary() {
        UUID id = readyDriver();
        service.submit(id);
        service.approve(id, "admin-1");
        service.activate(id, "admin-1");
        OnboardingSummary summary = service.deactivate(id, "admin-1", "Left the platform");
        assertEquals(OnboardingStatus.DEACTIVATED, summary.status());
        assertEquals("Left the platform", summary.latestReason());
    }
}
