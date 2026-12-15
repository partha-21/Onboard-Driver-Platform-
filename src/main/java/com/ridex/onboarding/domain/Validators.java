package com.ridex.onboarding.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** Field-format rules (India-specific; see docs/HLD.md assumptions). */
public final class Validators {
    private static final Pattern PHONE = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    /** State code (2 letters) + 13 digits, e.g. TN0720110012345. */
    private static final Pattern LICENCE = Pattern.compile("^[A-Z]{2}\\d{13}$");
    /** e.g. TN38AB1234 */
    private static final Pattern REGISTRATION = Pattern.compile("^[A-Z]{2}\\d{2}[A-Z]{1,3}\\d{4}$");

    private Validators() { }

    public static String normalizePhone(String raw) {
        if (raw == null) return null;
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() == 14 && digits.startsWith("0091")) return digits.substring(4);
        if (digits.length() == 12 && digits.startsWith("91")) return digits.substring(2);
        if (digits.length() == 11 && digits.startsWith("0")) return digits.substring(1);
        return digits;
    }

    public static String normalizeCode(String raw) {
        return raw == null ? null : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    public static boolean isValidPhone(String normalized) {
        return normalized != null && PHONE.matcher(normalized).matches();
    }

    public static boolean isValidEmail(String email) {
        return email != null && EMAIL.matcher(email).matches();
    }

    public static boolean isValidLicence(String normalized) {
        return normalized != null && LICENCE.matcher(normalized).matches();
    }

    public static boolean isValidRegistration(String normalized) {
        return normalized != null && REGISTRATION.matcher(normalized).matches();
    }

    public static String mask(String value) {
        if (value == null || value.length() <= 4) return value;
        return "X".repeat(value.length() - 4) + value.substring(value.length() - 4);
    }
}
