package com.ridex.onboarding.domain;

import java.time.LocalDate;
import java.util.List;

public class FileRefDocumentValidator implements DocumentValidator {
    @Override
    public boolean supports(DocumentType type) {
        return true;
    }

    @Override
    public List<String> validate(DocumentType type, String fileRef, LocalDate expiryDate, LocalDate today) {
        if (fileRef == null || fileRef.isBlank()) return List.of(type + ": file reference is required");
        if (fileRef.length() > 500) return List.of(type + ": file reference is too long");
        return List.of();
    }
}
