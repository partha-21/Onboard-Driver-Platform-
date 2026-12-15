package com.ridex.onboarding.web;

import com.ridex.onboarding.application.OnboardingService;
import com.ridex.onboarding.application.OnboardingSummary;
import com.ridex.onboarding.domain.OnboardingStatus;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Admin API. The X-Admin-Id header is a stand-in for a validated JWT with an ADMIN role;
 * it is also what lands in the audit trail as the actor.
 */
@RestController
@RequestMapping("/api/v1/admin/applications")
public class AdminController {
    static final String ADMIN_HEADER = "X-Admin-Id";
    private final OnboardingService service;

    public AdminController(OnboardingService service) {
        this.service = service;
    }

    /** A missing header is rejected by Spring; a blank one is rejected here. Both give 401. */
    static String admin(String adminId) {
        if (adminId == null || adminId.isBlank()) throw new MissingAdminException();
        String trimmed = adminId.trim();
        if (trimmed.length() > 100) {
            throw new com.ridex.onboarding.domain.ValidationException("X-Admin-Id must be at most 100 characters");
        }
        return trimmed;
    }

    @GetMapping
    public List<OnboardingSummary> list(@RequestHeader(ADMIN_HEADER) String adminId,
                                        @RequestParam(defaultValue = "UNDER_REVIEW") OnboardingStatus status) {
        admin(adminId);
        return service.listByStatus(status);
    }

    @GetMapping("/all")
    public List<OnboardingSummary> listAll(@RequestHeader(ADMIN_HEADER) String adminId) {
        admin(adminId);
        return service.listAll();
    }

    @PostMapping("/{id}/approve")
    public OnboardingSummary approve(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id) {
        return service.approve(id, admin(adminId));
    }

    @PostMapping("/{id}/reject")
    public OnboardingSummary reject(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id,
                                    @Valid @RequestBody Requests.Review r) {
        return service.reject(id, admin(adminId), r.reason(), r.documents());
    }

    @PostMapping("/{id}/request-info")
    public OnboardingSummary requestInfo(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id,
                                         @Valid @RequestBody Requests.Review r) {
        return service.requestMoreInfo(id, admin(adminId), r.reason(), r.documents());
    }

    @PostMapping("/{id}/activate")
    public OnboardingSummary activate(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id) {
        return service.activate(id, admin(adminId));
    }

    @PostMapping("/{id}/suspend")
    public OnboardingSummary suspend(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id,
                                     @Valid @RequestBody Requests.Reason r) {
        return service.suspend(id, admin(adminId), r.reason());
    }

    @PostMapping("/{id}/reinstate")
    public OnboardingSummary reinstate(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id) {
        return service.reinstate(id, admin(adminId));
    }

    @PostMapping("/{id}/deactivate")
    public OnboardingSummary deactivate(@RequestHeader(ADMIN_HEADER) String adminId, @PathVariable UUID id,
                                        @Valid @RequestBody Requests.Reason r) {
        return service.deactivate(id, admin(adminId), r.reason());
    }
}
