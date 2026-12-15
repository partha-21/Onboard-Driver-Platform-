package com.ridex.onboarding.application.ai;

import java.util.Optional;

/** Keeps untrusted text (names, notes, questions) from steering the model, and model output from misbehaving. */
public final class PromptSanitizer {
    private PromptSanitizer() { }

    /** Single-line, no control characters or markup-ish characters, length-capped. */
    public static String clean(String raw, int maxLength) {
        if (raw == null) return "";
        String s = raw.replaceAll("\\p{Cntrl}", " ").replaceAll("[<>`]", "").replaceAll("\\s+", " ").trim();
        return s.length() > maxLength ? s.substring(0, maxLength).trim() : s;
    }

    public static String firstName(String fullName) {
        String cleaned = clean(fullName, 60);
        return cleaned.isEmpty() ? "Driver" : cleaned.split(" ")[0];
    }

    /** Validates model output: non-blank, no code fences or control characters, length-capped. */
    public static Optional<String> cleanOutput(String raw, int maxLength) {
        if (raw == null) return Optional.empty();
        String s = raw.replace("\r", "").replace("```", "")
                .replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").replaceAll("\\n{3,}", "\n\n").trim();
        if (s.isEmpty()) return Optional.empty();
        return Optional.of(s.length() > maxLength ? s.substring(0, maxLength).trim() : s);
    }
}
