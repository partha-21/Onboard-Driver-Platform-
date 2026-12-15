package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.DomainEvent;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.ExpiryAlert;
import com.ridex.onboarding.domain.OnboardingStatus;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Daily job: suspends active drivers whose licence or documents have expired and warns those
 * who are about to. Warnings fire only on fixed days-left marks so no per-driver state is needed.
 * One driver failing never stops the scan; they are retried on the next run.
 */
public class DocumentExpiryService {
    private static final System.Logger LOG = System.getLogger(DocumentExpiryService.class.getName());
    static final String SYSTEM = "SYSTEM";
    static final Set<Long> WARNING_MARKS = Set.of(30L, 14L, 7L, 3L, 1L);

    private final DriverRepository repository;
    private final NotificationPort notifications;
    private final EventPublisher events;
    private final Clock clock;

    public DocumentExpiryService(DriverRepository repository, NotificationPort notifications,
                                 EventPublisher events, Clock clock) {
        this.repository = repository;
        this.notifications = notifications;
        this.events = events;
        this.clock = clock;
    }

    public ExpiryScanResult scan() {
        LocalDate today = LocalDate.now(clock);
        List<Driver> active = repository.findByStatus(OnboardingStatus.ACTIVE);
        List<UUID> suspended = new ArrayList<>();
        int warnings = 0;

        for (Driver driver : active) {
            try {
                List<ExpiryAlert> alerts = driver.expiryAlerts(today, 30);
                List<ExpiryAlert> expired = alerts.stream().filter(ExpiryAlert::isExpired).toList();
                if (!expired.isEmpty()) {
                    String reason = "Expired: " + expired.stream().map(ExpiryAlert::item)
                            .collect(Collectors.joining(", "));
                    driver.suspend(SYSTEM, reason, clock.instant());
                    List<DomainEvent> raised = driver.pullEvents();
                    repository.save(driver);
                    raised.forEach(events::publish);
                    suspended.add(driver.id());
                    continue;
                }
                for (ExpiryAlert alert : alerts) {
                    if (WARNING_MARKS.contains(alert.daysLeft())) {
                        notifications.notifyDriver(driver.id(), driver.phone(), "Reminder: " + alert.describe()
                                + ". Upload a renewed copy to stay active.");
                        warnings++;
                    }
                }
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.WARNING, "Expiry scan failed for driver " + driver.id()
                        + "; will retry on the next run", ex);
            }
        }
        return new ExpiryScanResult(active.size(), List.copyOf(suspended), warnings);
    }
}
