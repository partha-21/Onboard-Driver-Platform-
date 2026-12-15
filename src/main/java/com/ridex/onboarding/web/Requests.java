package com.ridex.onboarding.web;

import com.ridex.onboarding.application.ai.DecisionType;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.domain.VehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.Set;

/** Request DTOs. Bean Validation catches shape errors; the domain enforces business rules. */
public final class Requests {
    private Requests() { }

    public record Register(@NotBlank String phone, @NotBlank String email) { }

    public record Profile(@NotBlank String fullName, @NotBlank String city,
                          @NotBlank String licenceNumber, @NotNull LocalDate licenceExpiry) { }

    /** fileRef is the key of a file already uploaded to object storage (e.g. via a pre-signed URL). */
    public record DocumentUpload(@NotNull DocumentType type, @NotBlank String fileRef, LocalDate expiryDate) { }

    public record VehicleRegistration(@NotNull VehicleType type, @NotBlank String registrationNumber, String model) { }

    public record Review(@NotBlank String reason, Set<DocumentType> documents) { }

    public record Reason(@NotBlank String reason) { }

    public record Question(@NotBlank String question) { }

    public record DraftRequest(@NotNull DecisionType decision, String note) { }
}
