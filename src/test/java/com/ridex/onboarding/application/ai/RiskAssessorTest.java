package com.ridex.onboarding.application.ai;

import com.ridex.onboarding.domain.CheckOutcome;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.Driver;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.ridex.onboarding.support.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

class RiskAssessorTest {
    private final RiskAssessor assessor = new RiskAssessor();

    private static Driver withLicenceExpiringInDays(int days) {
        Driver d = registered();
        d.completeProfile("Arun Kumar", "Coimbatore", LICENCE, TODAY.plusDays(days), TODAY, NOW);
        return d;
    }

    private static boolean has(RiskAssessment r, String code) {
        return r.factors().stream().anyMatch(f -> f.code().equals(code));
    }

    @Test
    void cleanApplicationIsLowRiskAndRecommendsApproval() {
        RiskAssessment r = assessor.assess(underReview(), TODAY);
        assertEquals(0, r.score());
        assertEquals(RiskLevel.LOW, r.level());
        assertEquals(Recommendation.APPROVE, r.recommendation());
        assertTrue(r.factors().isEmpty());
    }

    @Test
    void flaggedBackgroundCheckAlwaysEscalates() {
        Driver d = underReview();
        d.recordBackgroundCheck(CheckOutcome.FLAGGED, "record found");
        RiskAssessment r = assessor.assess(d, TODAY);
        assertEquals(50, r.score());
        assertEquals(RiskLevel.HIGH, r.level());
        assertEquals(Recommendation.ESCALATE, r.recommendation());
        assertTrue(has(r, "BACKGROUND_FLAGGED"));
    }

    @Test
    void unavailableCheckAddsALittleRiskButStaysLow() {
        Driver d = underReview();
        d.recordBackgroundCheck(CheckOutcome.UNAVAILABLE, "timeout");
        RiskAssessment r = assessor.assess(d, TODAY);
        assertEquals(15, r.score());
        assertEquals(RiskLevel.LOW, r.level());
        assertTrue(has(r, "BACKGROUND_UNAVAILABLE"));
    }

    @Test
    void licenceExpiryTiers() {
        assertEquals(40, assessor.assess(withLicenceExpiringInDays(20), TODAY).score());
        assertEquals(30, assessor.assess(withLicenceExpiringInDays(60), TODAY).score());
        assertEquals(15, assessor.assess(withLicenceExpiringInDays(120), TODAY).score());
        assertEquals(0, assessor.assess(withLicenceExpiringInDays(400), TODAY).score());
    }

    @Test
    void licenceExpiringSoonAsksForMoreInfo() {
        RiskAssessment r = assessor.assess(withLicenceExpiringInDays(60), TODAY);
        assertEquals(RiskLevel.MEDIUM, r.level());
        assertEquals(Recommendation.REQUEST_MORE_INFO, r.recommendation());
    }

    @Test
    void expiringDocumentsAreCountedButLicenceDocumentIsNotDoubleCounted() {
        Driver d = readyToSubmit();
        d.addDocument(DocumentType.INSURANCE, "f", TODAY.plusDays(30), NOW);
        d.addDocument(DocumentType.VEHICLE_RC, "f", TODAY.plusDays(40), NOW);
        d.addDocument(DocumentType.DRIVING_LICENCE, "f", TODAY.plusDays(10), NOW);   // profile licence is +3y
        RiskAssessment r = assessor.assess(d, TODAY);
        assertEquals(20, r.score());
        assertTrue(r.factors().get(0).description().contains("INSURANCE"));
        assertFalse(r.factors().get(0).description().contains("DRIVING_LICENCE"));
    }

    @Test
    void resubmissionsRaiseRiskGradually() {
        Driver d = underReview();
        d.requestMoreInfo("admin", "need more", Set.of(), NOW);
        d.submit(POLICY, TODAY, NOW);
        assertTrue(has(assessor.assess(d, TODAY), "RESUBMITTED"));
        assertEquals(5, assessor.assess(d, TODAY).score());

        d.startReview("SYSTEM", "ok", NOW);
        d.requestMoreInfo("admin", "again", Set.of(), NOW);
        d.submit(POLICY, TODAY, NOW);
        RiskAssessment r = assessor.assess(d, TODAY);
        assertTrue(has(r, "REPEATED_RESUBMISSIONS"));
        assertEquals(15, r.score());
    }

    @Test
    void repeatedUploadsOfTheSameDocumentAreNoted() {
        Driver d = profileCompleted();
        for (int i = 0; i < 3; i++) d.addDocument(DocumentType.ID_PROOF, "v" + i, null, NOW);
        assertTrue(has(assessor.assess(d, TODAY), "DOCUMENT_REUPLOADS"));
    }

    @Test
    void scoreIsCappedAtOneHundred() {
        Driver d = readyToSubmit();
        d.recordBackgroundCheck(CheckOutcome.FLAGGED, "x");
        // 10 days before licence expiry: 50 (flag) + 40 (licence) + 20 (two expired docs) = 110
        RiskAssessment r = assessor.assess(d, TODAY.plusYears(3).minusDays(10));
        assertEquals(100, r.score());
        assertEquals(RiskLevel.HIGH, r.level());
    }
}
