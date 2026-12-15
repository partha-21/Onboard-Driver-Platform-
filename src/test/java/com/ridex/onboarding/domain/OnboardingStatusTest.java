package com.ridex.onboarding.domain;

import org.junit.jupiter.api.Test;

import static com.ridex.onboarding.domain.OnboardingStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class OnboardingStatusTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertTrue(REGISTERED.canTransitionTo(PROFILE_COMPLETED));
        assertTrue(PROFILE_COMPLETED.canTransitionTo(DOCUMENTS_SUBMITTED));
        assertTrue(DOCUMENTS_SUBMITTED.canTransitionTo(UNDER_REVIEW));
        assertTrue(UNDER_REVIEW.canTransitionTo(APPROVED));
        assertTrue(APPROVED.canTransitionTo(ACTIVE));
    }

    @Test
    void cannotSkipStages() {
        assertFalse(REGISTERED.canTransitionTo(APPROVED));
        assertFalse(PROFILE_COMPLETED.canTransitionTo(UNDER_REVIEW));
        assertFalse(DOCUMENTS_SUBMITTED.canTransitionTo(APPROVED));
        assertFalse(REJECTED.canTransitionTo(APPROVED));
        assertFalse(APPROVED.canTransitionTo(UNDER_REVIEW));
    }

    @Test
    void rejectedAndMoreInfoCanOnlyGoBackToSubmitted() {
        assertEquals(java.util.Set.of(DOCUMENTS_SUBMITTED), REJECTED.allowedNext());
        assertEquals(java.util.Set.of(DOCUMENTS_SUBMITTED), MORE_INFO_REQUIRED.allowedNext());
    }

    @Test
    void deactivatedIsTerminal() {
        assertTrue(DEACTIVATED.allowedNext().isEmpty());
    }

    @Test
    void noStateTransitionsToItself() {
        for (OnboardingStatus s : OnboardingStatus.values()) {
            assertFalse(s.canTransitionTo(s), s + " must not transition to itself");
        }
    }

    @Test
    void onlyFixableStatesAreEditable() {
        for (OnboardingStatus s : OnboardingStatus.values()) {
            boolean expected = s == PROFILE_COMPLETED || s == MORE_INFO_REQUIRED || s == REJECTED;
            assertEquals(expected, s.isEditable(), s.toString());
        }
    }
}
