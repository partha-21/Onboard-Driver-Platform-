package com.ridex.onboarding.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.ridex.onboarding.support.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

class DriverTest {

    // ---------------------------------------------------------- registration & profile

    @Test
    void registerNormalizesContactsAndStartsInRegistered() {
        Driver d = Driver.register(UUID.randomUUID(), "+91 98765 43210", " Arun@Example.com ", NOW);
        assertEquals("9876543210", d.phone());
        assertEquals("arun@example.com", d.email());
        assertEquals(OnboardingStatus.REGISTERED, d.status());
        assertEquals(1, d.history().size());
    }

    @Test
    void registerReportsEveryInvalidField() {
        ValidationException ex = assertThrows(ValidationException.class,
                () -> Driver.register(UUID.randomUUID(), "12345", "not-an-email", NOW));
        assertEquals(2, ex.errors().size());
    }

    @Test
    void completingProfileMovesToProfileCompleted() {
        Driver d = profileCompleted();
        assertEquals(OnboardingStatus.PROFILE_COMPLETED, d.status());
        assertEquals("TN0720110012345", d.licenceNumber());
        assertEquals("XXXXXXXXXXX2345", d.maskedLicenceNumber());
    }

    @Test
    void profileRejectsExpiredLicenceAndBadFormat() {
        Driver d = registered();
        ValidationException ex = assertThrows(ValidationException.class,
                () -> d.completeProfile("Arun", "Coimbatore", "BAD", TODAY.minusDays(1), TODAY, NOW));
        assertEquals(2, ex.errors().size());
        assertEquals(OnboardingStatus.REGISTERED, d.status());
    }

    @Test
    void cannotAddDocumentOrVehicleBeforeProfileIsComplete() {
        Driver d = registered();
        assertThrows(OperationNotAllowedException.class,
                () -> d.addDocument(DocumentType.ID_PROOF, "f", null, NOW));
        assertThrows(OperationNotAllowedException.class,
                () -> d.addVehicle(VehicleType.BIKE, "TN38AB1234", null));
    }

    // ---------------------------------------------------------- documents & vehicles

    @Test
    void reuploadCreatesNewVersionAndSupersedesOld() {
        Driver d = profileCompleted();
        d.addDocument(DocumentType.ID_PROOF, "v1", null, NOW);
        Document v2 = d.addDocument(DocumentType.ID_PROOF, "v2", null, NOW);

        assertEquals(2, v2.version());
        assertEquals(2, d.documents().size());
        assertEquals(DocumentStatus.SUPERSEDED, d.documents().get(0).status());
        assertEquals("v2", d.latestDocuments().get(DocumentType.ID_PROOF).fileRef());
    }

    @Test
    void vehicleRegistrationIsNormalizedValidatedAndUniquePerDriver() {
        Driver d = profileCompleted();
        Vehicle v = d.addVehicle(VehicleType.BIKE, "tn 38 ab 1234", "Shine");
        assertEquals("TN38AB1234", v.registrationNumber());

        assertThrows(ValidationException.class, () -> d.addVehicle(VehicleType.BIKE, "TN38AB1234", null));
        assertThrows(ValidationException.class, () -> d.addVehicle(VehicleType.CAB, "INVALID", null));
    }

    // ---------------------------------------------------------- submission rules

    @Test
    void submitListsEverythingThatIsMissing() {
        Driver d = profileCompleted();
        ValidationException ex = assertThrows(ValidationException.class, () -> d.submit(POLICY, TODAY, NOW));
        assertTrue(ex.errors().contains("Register at least one vehicle"));
        assertTrue(ex.errors().contains("Document missing: DRIVING_LICENCE"));
        assertEquals(6, ex.errors().size());
        assertEquals(OnboardingStatus.PROFILE_COMPLETED, d.status());
    }

    @Test
    void submitSucceedsWhenApplicationIsComplete() {
        Driver d = readyToSubmit();
        d.submit(POLICY, TODAY, NOW);
        assertEquals(OnboardingStatus.DOCUMENTS_SUBMITTED, d.status());
    }

    @Test
    void cabDriverMustAlsoProvidePermit() {
        Driver d = readyToSubmit();
        d.addVehicle(VehicleType.CAB, "TN01AB0001", "Swift");
        ValidationException ex = assertThrows(ValidationException.class, () -> d.submit(POLICY, TODAY, NOW));
        assertEquals(List.of("Document missing: PERMIT"), ex.errors());
    }

    @Test
    void submitFailsWhenARequiredDocumentHasExpired() {
        Driver d = readyToSubmit();
        d.addDocument(DocumentType.INSURANCE, "new", TODAY.minusDays(1), NOW);
        ValidationException ex = assertThrows(ValidationException.class, () -> d.submit(POLICY, TODAY, NOW));
        assertEquals(List.of("Document expired: INSURANCE"), ex.errors());
    }

    @Test
    void submitFailsWhenLicenceExpiredByTheTimeOfSubmission() {
        Driver d = readyToSubmit();
        ValidationException ex = assertThrows(ValidationException.class,
                () -> d.submit(POLICY, TODAY.plusYears(4), NOW));
        assertTrue(ex.errors().contains("Driving licence has expired"));
    }

    @Test
    void cannotSubmitTwice() {
        Driver d = readyToSubmit();
        d.submit(POLICY, TODAY, NOW);
        assertThrows(InvalidTransitionException.class, () -> d.submit(POLICY, TODAY, NOW));
    }

    // ---------------------------------------------------------- review workflow

    @Test
    void fullHappyPathEndsActiveWithCompleteAuditTrail() {
        Driver d = underReview();
        d.approve("admin-1", NOW);
        d.activate("admin-1", NOW);

        assertEquals(OnboardingStatus.ACTIVE, d.status());
        List<OnboardingStatus> path = d.history().stream().map(StatusHistoryEntry::to).toList();
        assertEquals(List.of(OnboardingStatus.REGISTERED, OnboardingStatus.PROFILE_COMPLETED,
                OnboardingStatus.DOCUMENTS_SUBMITTED, OnboardingStatus.UNDER_REVIEW,
                OnboardingStatus.APPROVED, OnboardingStatus.ACTIVE), path);
        assertEquals("admin-1", d.history().get(4).actor());
        assertTrue(d.latestDocuments().values().stream().allMatch(x -> x.status() == DocumentStatus.VERIFIED));
    }

    @Test
    void doubleApprovalIsRejected() {
        Driver d = underReview();
        d.approve("admin-1", NOW);
        assertThrows(InvalidTransitionException.class, () -> d.approve("admin-2", NOW));
    }

    @Test
    void cannotApproveBeforeReviewOrActivateBeforeApproval() {
        Driver submitted = readyToSubmit();
        submitted.submit(POLICY, TODAY, NOW);
        assertThrows(InvalidTransitionException.class, () -> submitted.approve("admin", NOW));
        assertThrows(InvalidTransitionException.class, () -> underReview().activate("admin", NOW));
    }

    @Test
    void rejectAndRequestInfoRequireAReason() {
        assertThrows(ValidationException.class, () -> underReview().reject("admin", " ", Set.of(), NOW));
        assertThrows(ValidationException.class, () -> underReview().requestMoreInfo("admin", null, Set.of(), NOW));
    }

    @Test
    void adminActionRequiresAnActor() {
        assertThrows(ValidationException.class, () -> underReview().approve(" ", NOW));
    }

    @Test
    void rejectedDocumentMustBeReuploadedBeforeResubmitting() {
        Driver d = underReview();
        d.reject("admin", "Insurance is blurry", Set.of(DocumentType.INSURANCE), NOW);
        assertEquals(OnboardingStatus.REJECTED, d.status());

        ValidationException ex = assertThrows(ValidationException.class, () -> d.submit(POLICY, TODAY, NOW));
        assertEquals(List.of("Document rejected, upload a new version: INSURANCE"), ex.errors());
    }

    @Test
    void rejectedDriverCanFixAndResubmit() {
        Driver d = underReview();
        d.reject("admin", "Insurance is blurry", Set.of(DocumentType.INSURANCE), NOW);
        d.addDocument(DocumentType.INSURANCE, "clear-scan", TODAY.plusYears(1), NOW);
        d.submit(POLICY, TODAY, NOW);
        assertEquals(OnboardingStatus.DOCUMENTS_SUBMITTED, d.status());
        assertEquals(2, d.latestDocuments().get(DocumentType.INSURANCE).version());
    }

    @Test
    void requestMoreInfoThenResubmit() {
        Driver d = underReview();
        d.requestMoreInfo("admin", "Please add a second ID", Set.of(), NOW);
        assertEquals(OnboardingStatus.MORE_INFO_REQUIRED, d.status());
        d.submit(POLICY, TODAY, NOW);
        assertEquals(OnboardingStatus.DOCUMENTS_SUBMITTED, d.status());
    }

    @Test
    void rejectingADocumentThatWasNeverUploadedFails() {
        assertThrows(ValidationException.class,
                () -> underReview().reject("admin", "reason", Set.of(DocumentType.PERMIT), NOW));
    }

    @Test
    void applicationIsLockedWhileUnderReview() {
        Driver d = underReview();
        assertThrows(OperationNotAllowedException.class, () -> d.addDocument(DocumentType.ID_PROOF, "x", null, NOW));
        assertThrows(OperationNotAllowedException.class, () -> d.addVehicle(VehicleType.BIKE, "TN01AB0002", null));
        assertThrows(OperationNotAllowedException.class,
                () -> d.completeProfile("Arun", "Chennai", LICENCE, TODAY.plusYears(2), TODAY, NOW));
    }

    // ---------------------------------------------------------- active lifecycle

    @Test
    void activeDriverCanBeSuspendedAndReinstated() {
        Driver d = underReview();
        d.approve("admin", NOW);
        d.activate("admin", NOW);
        d.suspend("admin", "Safety complaint", NOW);
        assertEquals(OnboardingStatus.SUSPENDED, d.status());
        d.reinstate("admin", NOW);
        assertEquals(OnboardingStatus.ACTIVE, d.status());
    }

    @Test
    void reinstateOnlyWorksFromSuspended() {
        Driver d = underReview();
        d.approve("admin", NOW);
        assertThrows(InvalidTransitionException.class, () -> d.reinstate("admin", NOW));
    }

    @Test
    void deactivatedDriverCannotComeBack() {
        Driver d = underReview();
        d.approve("admin", NOW);
        d.activate("admin", NOW);
        d.deactivate("admin", "Left platform", NOW);
        assertThrows(InvalidTransitionException.class, () -> d.activate("admin", NOW));
        assertThrows(InvalidTransitionException.class, () -> d.reinstate("admin", NOW));
    }

    // ---------------------------------------------------------- events & snapshots

    @Test
    void everyTransitionRaisesOneEventAndPullClearsThem() {
        Driver d = readyToSubmit();
        assertEquals(2, d.pullEvents().size());           // registered + profile completed
        d.submit(POLICY, TODAY, NOW);
        d.startReview("SYSTEM", "ok", NOW);
        List<DomainEvent> events = d.pullEvents();
        assertEquals(2, events.size());
        assertEquals(OnboardingStatus.UNDER_REVIEW, ((DriverStatusChanged) events.get(1)).to());
        assertTrue(d.pullEvents().isEmpty());
    }

    @Test
    void copyIsAnIndependentSnapshot() {
        Driver original = profileCompleted();
        Driver snapshot = original.copy();
        original.addDocument(DocumentType.ID_PROOF, "x", null, NOW);
        assertEquals(0, snapshot.documents().size());
        assertEquals(OnboardingStatus.PROFILE_COMPLETED, snapshot.status());
    }

    // ---------------------------------------------------------- review-finding regressions

    @Test
    void rejectedOptionalDocumentStillBlocksResubmission() {
        Driver d = readyToSubmit();                       // bike driver: PERMIT is not required
        d.addDocument(DocumentType.PERMIT, "files/permit", TODAY.plusYears(1), NOW);
        d.submit(POLICY, TODAY, NOW);
        d.startReview("SYSTEM", "ok", NOW);
        d.requestMoreInfo("admin", "Permit is unreadable", Set.of(DocumentType.PERMIT), NOW);

        ValidationException ex = assertThrows(ValidationException.class, () -> d.submit(POLICY, TODAY, NOW));
        assertEquals(List.of("Document rejected, upload a new version: PERMIT"), ex.errors());

        d.addDocument(DocumentType.PERMIT, "files/permit-v2", TODAY.plusYears(1), NOW);
        d.submit(POLICY, TODAY, NOW);
        assertEquals(OnboardingStatus.DOCUMENTS_SUBMITTED, d.status());
    }

    @Test
    void approveOnlyVerifiesPendingDocuments() {
        Driver d = underReview();
        d.approve("admin", NOW);
        assertTrue(d.latestDocuments().values().stream().allMatch(x -> x.status() == DocumentStatus.VERIFIED));
        assertTrue(d.documents().stream().noneMatch(x -> x.status() == DocumentStatus.REJECTED));
    }

    @Test
    void addDocumentGuardsItsOwnInvariants() {
        Driver d = profileCompleted();
        assertThrows(ValidationException.class, () -> d.addDocument(null, "f", null, NOW));
        assertThrows(ValidationException.class, () -> d.addDocument(DocumentType.ID_PROOF, " ", null, NOW));
        assertThrows(ValidationException.class, () -> d.addDocument(DocumentType.ID_PROOF, null, null, NOW));
        assertEquals(0, d.documents().size());
    }

    // ---------------------------------------------------------- upgrade: checks, expiry, renewals, persistence

    @Test
    void backgroundCheckOutcomeIsRecordedAndDetailIsCapped() {
        Driver d = readyToSubmit();
        d.recordBackgroundCheck(CheckOutcome.FLAGGED, "x".repeat(500));
        assertEquals(CheckOutcome.FLAGGED, d.checkOutcome());
        assertEquals(300, d.checkDetail().length());
    }

    @Test
    void liveDriversCanRenewDocumentsButNotEditVehicles() {
        Driver d = underReview();
        d.approve("admin", NOW);
        d.activate("admin", NOW);
        Document renewed = d.addDocument(DocumentType.INSURANCE, "renewed", TODAY.plusYears(2), NOW);
        assertEquals(2, renewed.version());
        assertEquals(DocumentStatus.PENDING, renewed.status());
        assertThrows(OperationNotAllowedException.class, () -> d.addVehicle(VehicleType.BIKE, "TN01AB0009", null));

        d.suspend("admin", "complaint", NOW);
        assertTrue(d.acceptsDocuments());
    }

    @Test
    void expiryAlertsAreSortedSoonestFirstAndFilteredByWindow() {
        Driver d = registered();
        d.completeProfile("Arun Kumar", "Coimbatore", LICENCE, TODAY.plusDays(20), TODAY, NOW);
        d.addDocument(DocumentType.INSURANCE, "f", TODAY.plusDays(5), NOW);
        d.addDocument(DocumentType.VEHICLE_RC, "f", TODAY.plusDays(200), NOW);

        List<ExpiryAlert> alerts = d.expiryAlerts(TODAY, 30);
        assertEquals(2, alerts.size());
        assertEquals("INSURANCE", alerts.get(0).item());
        assertEquals(5, alerts.get(0).daysLeft());
        assertEquals("LICENCE_NUMBER_VALIDITY", alerts.get(1).item());
    }

    @Test
    void expiredItemsHaveNegativeDaysLeftAndReadableDescriptions() {
        Driver d = profileCompleted();
        d.addDocument(DocumentType.INSURANCE, "f", TODAY.minusDays(3), NOW);
        ExpiryAlert alert = d.expiryAlerts(TODAY, 30).get(0);
        assertTrue(alert.isExpired());
        assertEquals("INSURANCE expired 3 day(s) ago", alert.describe());
        assertEquals("X expires today", new ExpiryAlert("X", TODAY, 0).describe());
        assertEquals("X expires in 7 day(s)", new ExpiryAlert("X", TODAY, 7).describe());
    }

    @Test
    void rehydrateRebuildsTheSameAggregateWithoutEvents() {
        Driver original = underReview();
        original.recordBackgroundCheck(CheckOutcome.CLEAR, "clear");
        original.assignVersion(7);
        Driver copy = Driver.rehydrate(original.id(), original.phone(), original.email(), original.createdAt(),
                original.fullName(), original.city(), original.licenceNumber(), original.licenceExpiry(),
                original.status(), original.checkOutcome(), original.checkDetail(), original.documents(),
                original.vehicles(), original.history(), original.version());

        assertEquals(original.status(), copy.status());
        assertEquals(7, copy.version());
        assertEquals(original.documents(), copy.documents());
        assertEquals(original.history(), copy.history());
        assertEquals(CheckOutcome.CLEAR, copy.checkOutcome());
        assertTrue(copy.pullEvents().isEmpty());
        copy.approve("admin", NOW);                      // still a working aggregate
        assertEquals(OnboardingStatus.APPROVED, copy.status());
    }
}
