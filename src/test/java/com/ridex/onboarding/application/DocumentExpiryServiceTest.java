package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.DriverStatusChanged;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.infrastructure.InMemoryDriverRepository;
import com.ridex.onboarding.support.TestApp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.ridex.onboarding.support.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

class DocumentExpiryServiceTest {
    private TestApp app;
    private final List<String> notifications = new ArrayList<>();
    private DocumentExpiryService expiry;

    @BeforeEach
    void setUp() {
        notifications.clear();
        app = new TestApp();
        expiry = newExpiryService(app);
    }

    private DocumentExpiryService newExpiryService(TestApp a) {
        return new DocumentExpiryService(a.repo, (id, phone, msg) -> notifications.add(msg), a.events::add, a.clock);
    }

    private Driver load(UUID id) {
        return app.repo.findById(id).orElseThrow();
    }

    @Test
    void warnsOnlyOnTheWarningMarks() {
        app.activeDriver("9876543210", "a@example.com", "TN38AB1234", TODAY.plusDays(40));

        app.clock.advance(Duration.ofDays(10));                 // 30 days left
        ExpiryScanResult r = expiry.scan();
        assertEquals(1, r.driversScanned());
        assertEquals(1, r.warningsSent());
        assertTrue(notifications.get(0).contains("INSURANCE expires in 30 day(s)"));

        app.clock.advance(Duration.ofDays(1));                  // 29 days left: no mark
        assertEquals(0, expiry.scan().warningsSent());
    }

    @Test
    void suspendsDriversWithExpiredDocumentsAndRecordsWhy() {
        UUID id = app.activeDriver("9876543210", "a@example.com", "TN38AB1234", TODAY.plusDays(40));
        app.clock.advance(Duration.ofDays(41));

        ExpiryScanResult r = expiry.scan();
        assertEquals(List.of(id), r.suspended());
        Driver d = load(id);
        assertEquals(OnboardingStatus.SUSPENDED, d.status());
        assertEquals("SYSTEM", d.history().get(d.history().size() - 1).actor());
        assertEquals("Expired: INSURANCE", d.history().get(d.history().size() - 1).reason());
        assertTrue(app.events.stream().anyMatch(e -> e instanceof DriverStatusChanged c
                && c.to() == OnboardingStatus.SUSPENDED));
    }

    @Test
    void onlyActiveDriversAreScanned() {
        app.underReviewDriver("9876543210", "a@example.com", "TN38AB1234");
        app.clock.advance(Duration.ofDays(1000));
        ExpiryScanResult r = expiry.scan();
        assertEquals(0, r.driversScanned());
        assertTrue(r.suspended().isEmpty());
    }

    @Test
    void renewedDocumentLetsAnAdminReinstateTheDriver() {
        UUID id = app.activeDriver("9876543210", "a@example.com", "TN38AB1234", TODAY.plusDays(40));
        app.clock.advance(Duration.ofDays(41));
        expiry.scan();
        assertEquals(OnboardingStatus.SUSPENDED, load(id).status());

        app.service.uploadDocument(id, DocumentType.INSURANCE, "files/insurance-renewed", TODAY.plusDays(41).plusYears(1));
        assertEquals(OnboardingStatus.ACTIVE, app.service.reinstate(id, "admin-1").status());
        assertEquals(com.ridex.onboarding.domain.DocumentStatus.VERIFIED,
                load(id).latestDocuments().get(DocumentType.INSURANCE).status());

        ExpiryScanResult next = expiry.scan();
        assertTrue(next.suspended().isEmpty());
        assertEquals(OnboardingStatus.ACTIVE, load(id).status());
    }

    @Test
    void oneDriverFailingDoesNotStopTheScan() {
        UUID[] failFor = new UUID[1];
        InMemoryDriverRepository flaky = new InMemoryDriverRepository() {
            @Override
            public synchronized Driver save(Driver driver) {
                if (driver.id().equals(failFor[0])) throw new ConcurrentUpdateException("simulated conflict");
                return super.save(driver);
            }
        };
        TestApp flakyApp = new TestApp(flaky);
        DocumentExpiryService service = newExpiryService(flakyApp);

        UUID first = flakyApp.activeDriver("9876543210", "a@example.com", "TN38AB1234", TODAY.plusDays(40));
        UUID second = flakyApp.activeDriver("9123456780", "b@example.com", "TN38AB5678", TODAY.plusDays(40));
        failFor[0] = first;
        flakyApp.clock.advance(Duration.ofDays(41));

        ExpiryScanResult r = service.scan();
        assertEquals(List.of(second), r.suspended());
        assertEquals(OnboardingStatus.ACTIVE, flaky.findById(first).orElseThrow().status());
    }
}
