package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.support.TestApp;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FunnelMetricsServiceTest {

    @Test
    void emptySystemReportsZerosAndNoAverage() {
        TestApp app = new TestApp();
        FunnelReport r = new FunnelMetricsService(app.repo, app.clock).report();
        assertEquals(0, r.totalDrivers());
        assertEquals(0.0, r.activationRatePercent());
        assertNull(r.averageHoursToDecision());
        assertTrue(r.stuckUnderReview().isEmpty());
        assertEquals(OnboardingStatus.values().length, r.byStatus().size());
    }

    @Test
    void reportsCountsRatesDecisionTimeAndStuckApplications() {
        TestApp app = new TestApp();
        UUID approved = app.underReviewDriver("9876543210", "a@example.com", "TN38AB1234");
        UUID waiting = app.underReviewDriver("9123456780", "b@example.com", "TN38AB5678");
        app.service.register("9000000001", "c@example.com");

        app.clock.advance(Duration.ofHours(5));
        app.service.approve(approved, "admin-1");
        app.service.activate(approved, "admin-1");
        app.clock.advance(Duration.ofHours(50));

        FunnelReport r = new FunnelMetricsService(app.repo, app.clock).report();
        assertEquals(3, r.totalDrivers());
        assertEquals(1, (int) r.byStatus().get(OnboardingStatus.ACTIVE));
        assertEquals(1, (int) r.byStatus().get(OnboardingStatus.UNDER_REVIEW));
        assertEquals(1, (int) r.byStatus().get(OnboardingStatus.REGISTERED));
        assertEquals(33.3, r.activationRatePercent());
        assertEquals(0.0, r.resubmissionRatePercent());
        assertEquals(5.0, r.averageHoursToDecision());
        assertEquals(java.util.List.of(waiting), r.stuckUnderReview());
    }

    @Test
    void resubmissionRateCountsDriversWhoSubmittedMoreThanOnce() {
        TestApp app = new TestApp();
        UUID fixer = app.underReviewDriver("9876543210", "a@example.com", "TN38AB1234");
        app.underReviewDriver("9123456780", "b@example.com", "TN38AB5678");
        app.service.requestMoreInfo(fixer, "admin-1", "need a clearer photo", Set.of());
        app.service.submit(fixer);

        FunnelReport r = new FunnelMetricsService(app.repo, app.clock).report();
        assertEquals(50.0, r.resubmissionRatePercent());
    }
}
