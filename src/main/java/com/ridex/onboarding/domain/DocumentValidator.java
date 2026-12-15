package com.ridex.onboarding.domain;

import java.time.LocalDate;
import java.util.List;

/** Strategy: one validator per concern. A new document type = enum value + (optionally) a validator. */
public interface DocumentValidator {
    boolean supports(DocumentType type);

    List<String> validate(DocumentType type, String fileRef, LocalDate expiryDate, LocalDate today);
}
