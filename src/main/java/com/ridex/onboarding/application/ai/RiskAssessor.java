package com.ridex.onboarding.application.ai;

import com.ridex.onboarding.domain.CheckOutcome;
import com.ridex.onboarding.domain.Document;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic, explainable risk scoring. Every point in the score maps to a named factor
 * a reviewer can read, so the result can be audited and unit-tested. Runs with or without an LLM.
 */
public class RiskAssessor {
    static final int HIGH_THRESHOLD = 50;
    static final int MEDIUM_THRESHOLD = 25;

    public RiskAssessment assess(Driver driver, LocalDate today) {
        List<RiskFactor> factors = new ArrayList<>();

        if (driver.checkOutcome() == CheckOutcome.FLAGGED) {
            factors.add(new RiskFactor("BACKGROUND_FLAGGED", RiskLevel.HIGH,
                    "Background check flagged this driver", 50));
        } else if (driver.checkOutcome() == CheckOutcome.UNAVAILABLE) {
            factors.add(new RiskFactor("BACKGROUND_UNAVAILABLE", RiskLevel.MEDIUM,
                    "Background check could not be completed", 15));
        }

        if (driver.licenceExpiry() != null) {
            long days = ChronoUnit.DAYS.between(today, driver.licenceExpiry());
            if (days <= 30) {
                factors.add(new RiskFactor("LICENCE_EXPIRING_SOON", RiskLevel.HIGH,
                        "Licence expires in " + Math.max(days, 0) + " day(s)", 40));
            } else if (days <= 90) {
                factors.add(new RiskFactor("LICENCE_EXPIRING_SOON", RiskLevel.MEDIUM,
                        "Licence expires in " + days + " days", 30));
            } else if (days <= 180) {
                factors.add(new RiskFactor("LICENCE_EXPIRING", RiskLevel.LOW,
                        "Licence expires in " + days + " days", 15));
            }
        }

        // The licence document is already covered by the licence factor above; don't count it twice.
        List<String> expiringDocs = driver.latestDocuments().values().stream()
                .filter(d -> d.type() != DocumentType.DRIVING_LICENCE)
                .filter(d -> d.expiryDate() != null && ChronoUnit.DAYS.between(today, d.expiryDate()) <= 60)
                .map(d -> d.type().name())
                .toList();
        if (!expiringDocs.isEmpty()) {
            factors.add(new RiskFactor("DOCUMENT_EXPIRING_SOON",
                    expiringDocs.size() >= 2 ? RiskLevel.MEDIUM : RiskLevel.LOW,
                    "Expiring within 60 days: " + String.join(", ", expiringDocs),
                    Math.min(20, 10 * expiringDocs.size())));
        }

        long submissions = driver.history().stream()
                .filter(h -> h.to() == OnboardingStatus.DOCUMENTS_SUBMITTED).count();
        if (submissions >= 3) {
            factors.add(new RiskFactor("REPEATED_RESUBMISSIONS", RiskLevel.MEDIUM,
                    "Application submitted " + submissions + " times", 15));
        } else if (submissions == 2) {
            factors.add(new RiskFactor("RESUBMITTED", RiskLevel.LOW, "Application resubmitted once", 5));
        }

        int maxVersion = driver.documents().stream().mapToInt(Document::version).max().orElse(1);
        if (maxVersion >= 3) {
            factors.add(new RiskFactor("DOCUMENT_REUPLOADS", RiskLevel.LOW,
                    "A document was uploaded " + maxVersion + " times", 10));
        }

        int score = Math.min(100, factors.stream().mapToInt(RiskFactor::points).sum());
        RiskLevel level = score >= HIGH_THRESHOLD ? RiskLevel.HIGH
                : score >= MEDIUM_THRESHOLD ? RiskLevel.MEDIUM : RiskLevel.LOW;
        Recommendation recommendation = driver.checkOutcome() == CheckOutcome.FLAGGED || level == RiskLevel.HIGH
                ? Recommendation.ESCALATE
                : level == RiskLevel.MEDIUM ? Recommendation.REQUEST_MORE_INFO : Recommendation.APPROVE;
        return new RiskAssessment(score, level, recommendation, List.copyOf(factors));
    }
}
