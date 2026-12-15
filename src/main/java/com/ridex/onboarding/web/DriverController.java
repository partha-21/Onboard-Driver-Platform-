package com.ridex.onboarding.web;

import com.ridex.onboarding.application.OnboardingService;
import com.ridex.onboarding.application.OnboardingSummary;
import com.ridex.onboarding.application.ai.AssistantAnswer;
import com.ridex.onboarding.application.ai.DriverCopilotService;
import com.ridex.onboarding.domain.DocumentType;
import com.ridex.onboarding.infrastructure.DocumentStorageService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Driver-facing API. Assumption: an upstream gateway authenticates the caller and
 * guarantees that {id} belongs to them (see docs/HLD.md, "Security").
 */
@RestController
@RequestMapping("/api/v1/drivers")
public class DriverController {
    private final OnboardingService service;
    private final DriverCopilotService copilot;
    private final DocumentStorageService storage;

    public DriverController(OnboardingService service, DriverCopilotService copilot, DocumentStorageService storage) {
        this.service = service;
        this.copilot = copilot;
        this.storage = storage;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OnboardingSummary register(@Valid @RequestBody Requests.Register request) {
        return service.register(request.phone(), request.email());
    }

    @PutMapping("/{id}/profile")
    public OnboardingSummary profile(@PathVariable UUID id, @Valid @RequestBody Requests.Profile r) {
        return service.completeProfile(id, r.fullName(), r.city(), r.licenceNumber(), r.licenceExpiry());
    }

    @PostMapping("/{id}/documents")
    @ResponseStatus(HttpStatus.CREATED)
    public OnboardingSummary uploadDocument(@PathVariable UUID id, @Valid @RequestBody Requests.DocumentUpload r) {
        return service.uploadDocument(id, r.type(), r.fileRef(), r.expiryDate());
    }

    @PostMapping(value = "/{id}/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OnboardingSummary uploadDocumentFile(
            @PathVariable UUID id,
            @RequestParam("type") DocumentType type,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "expiryDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate) {
        DocumentStorageService.StoredFile stored = storage.store(id, file);
        try {
            return service.uploadDocument(id, type, stored.fileRef(), expiryDate);
        } catch (RuntimeException ex) {
            storage.deleteQuietly(stored.path());
            throw ex;
        }
    }

    @GetMapping("/{id}/files/{filename}")
    public ResponseEntity<Resource> downloadDocumentFile(@PathVariable UUID id, @PathVariable String filename) {
        DocumentStorageService.LoadedFile loaded = storage.load(id, filename);
        return ResponseEntity.ok()
                .contentType(loaded.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(loaded.filename()).build().toString())
                .body(loaded.resource());
    }

    @PostMapping("/{id}/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public OnboardingSummary addVehicle(@PathVariable UUID id, @Valid @RequestBody Requests.VehicleRegistration r) {
        return service.addVehicle(id, r.type(), r.registrationNumber(), r.model());
    }

    @PostMapping("/{id}/submit")
    public OnboardingSummary submit(@PathVariable UUID id) {
        return service.submit(id);
    }

    @GetMapping("/{id}/onboarding-status")
    public OnboardingSummary status(@PathVariable UUID id) {
        return service.getSummary(id);
    }

    /** Ask about your own application ("why was I rejected?", "what do I do next?"). Rate-limited. */
    @PostMapping("/{id}/assistant")
    public AssistantAnswer ask(@PathVariable UUID id, @Valid @RequestBody Requests.Question r) {
        return copilot.answer(id, r.question());
    }
}
