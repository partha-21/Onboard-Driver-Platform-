package com.ridex.onboarding.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Immutable. A re-upload creates a new version; the previous one becomes SUPERSEDED. */
public record Document(UUID id, DocumentType type, String fileRef, LocalDate expiryDate,
                       int version, DocumentStatus status, Instant uploadedAt) {

    public Document withStatus(DocumentStatus newStatus) {
        return new Document(id, type, fileRef, expiryDate, version, newStatus, uploadedAt);
    }

    public boolean isActive() {
        return status != DocumentStatus.SUPERSEDED;
    }
}
