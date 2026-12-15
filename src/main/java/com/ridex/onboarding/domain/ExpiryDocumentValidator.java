package com.ridex.onboarding.domain;

import java.time.LocalDate;
import java.util.List;

public class ExpiryDocumentValidator implements DocumentValidator {
    @Override
    public boolean supports(DocumentType type) {
        return type.requiresExpiry();
    }

    @Override
    public List<String> validate(DocumentType type, String fileRef, LocalDate expiryDate, LocalDate today) {
        if (expiryDate == null) return List.of(type + ": expiry date is required");
        if (!expiryDate.isAfter(today)) return List.of(type + ": document has expired");
        return List.of();
    }
}
