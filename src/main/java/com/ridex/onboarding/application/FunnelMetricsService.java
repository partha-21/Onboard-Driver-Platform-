package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.StatusHistoryEntry;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Funnel drop-off, time-to-decision and stuck applications, computed from each driver's audit history. */
public class FunnelMetricsService {
    static final Duration STUCK_AFTER = Duration.ofHours(48);

    private final DriverRepository repository;
    private final Clock clock;

    public FunnelMetricsService(DriverRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public FunnelReport report() {
        List<Driver> drivers = repository.findAll();
        Instant now = clock.instant();

        Map<OnboardingStatus, Integer> byStatus = new EnumMap<>(OnboardingStatus.class);
        for (OnboardingStatus s : OnboardingStatus.values()) byStatus.put(s, 0);

        int everActive = 0, submitted = 0, resubmitted = 0;
        List<Double> decisionHours = new ArrayList<>();
        List<UUID> stuck = new ArrayList<>();

        for (Driver d : drivers) {
            byStatus.merge(d.status(), 1, Integer::sum);
            List<StatusHistoryEntry> history = d.history();

            if (history.stream().anyMatch(h -> h.to() == OnboardingStatus.ACTIVE)) everActive++;
            long submissions = history.stream().filter(h -> h.to() == OnboardingStatus.DOCUMENTS_SUBMITTED).count();
            if (submissions >= 1) submitted++;
            if (submissions >= 2) resubmitted++;

            Instant submittedAt = null;
            for (StatusHistoryEntry h : history) {
                if (h.to() == OnboardingStatus.DOCUMENTS_SUBMITTED) {
                    submittedAt = h.at();
                } else if (submittedAt != null && isDecision(h.to())) {
                    decisionHours.add(Duration.between(submittedAt, h.at()).toMinutes() / 60.0);
                    submittedAt = null;
                }
            }
            if (d.status() == OnboardingStatus.UNDER_REVIEW) {
                StatusHistoryEntry last = history.get(history.size() - 1);
                if (Duration.between(last.at(), now).compareTo(STUCK_AFTER) > 0) stuck.add(d.id());
            }
        }

        Double avg = decisionHours.isEmpty() ? null
                : decisionHours.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return new FunnelReport(drivers.size(), byStatus,
                percent(everActive, drivers.size()), percent(resubmitted, submitted), avg, List.copyOf(stuck));
    }

    private static boolean isDecision(OnboardingStatus s) {
        return s == OnboardingStatus.APPROVED || s == OnboardingStatus.REJECTED
                || s == OnboardingStatus.MORE_INFO_REQUIRED;
    }

    private static double percent(int part, int whole) {
        return whole == 0 ? 0.0 : Math.round(part * 1000.0 / whole) / 10.0;
    }
}
