package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.BackgroundCheckResult.Outcome;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MockBackgroundCheckAdapterTest {
    private final MockBackgroundCheckAdapter adapter = new MockBackgroundCheckAdapter();

    @Test
    void outcomeDependsOnLicenceSuffix() {
        assertEquals(Outcome.CLEAR, adapter.check("TN0720110012345", "Arun").outcome());
        assertEquals(Outcome.FLAGGED, adapter.check("TN0720110010000", "Arun").outcome());
        assertEquals(Outcome.UNAVAILABLE, adapter.check("TN0720110019999", "Arun").outcome());
    }

    @Test
    void nullLicenceIsReportedAsUnavailableNotACrash() {
        assertEquals(Outcome.UNAVAILABLE, adapter.check(null, "Arun").outcome());
    }
}
