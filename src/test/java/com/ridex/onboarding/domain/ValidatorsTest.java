package com.ridex.onboarding.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ValidatorsTest {

    @Test
    void normalizesIndianPhoneFormats() {
        assertEquals("9876543210", Validators.normalizePhone("+91 98765-43210"));
        assertEquals("9876543210", Validators.normalizePhone("09876543210"));
        assertEquals("9876543210", Validators.normalizePhone("9876543210"));
    }

    @Test
    void phoneMustStartWithSixToNineAndHaveTenDigits() {
        assertTrue(Validators.isValidPhone("9876543210"));
        assertFalse(Validators.isValidPhone("5876543210"));
        assertFalse(Validators.isValidPhone("98765"));
        assertFalse(Validators.isValidPhone(null));
    }

    @Test
    void licenceAndRegistrationFormats() {
        assertTrue(Validators.isValidLicence(Validators.normalizeCode("tn07 2011 0012345")));
        assertFalse(Validators.isValidLicence("TN07"));
        assertTrue(Validators.isValidRegistration(Validators.normalizeCode("tn-38-ab-1234")));
        assertFalse(Validators.isValidRegistration("1234TN38AB"));
    }

    @Test
    void masksAllButLastFourCharacters() {
        assertEquals("XXXXXXXXXXX2345", Validators.mask("TN0720110012345"));
        assertEquals("123", Validators.mask("123"));
        assertNull(Validators.mask(null));
    }

    @Test
    void normalizesDoubleZeroCountryPrefix() {
        assertEquals("9876543210", Validators.normalizePhone("0091 98765 43210"));
    }
}
