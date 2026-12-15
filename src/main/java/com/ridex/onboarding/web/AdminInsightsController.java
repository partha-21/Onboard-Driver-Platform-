package com.ridex.onboarding.web;

import com.ridex.onboarding.application.DocumentExpiryService;
import com.ridex.onboarding.application.ExpiryScanResult;
import com.ridex.onboarding.application.FunnelMetricsService;
import com.ridex.onboarding.application.FunnelReport;
import com.ridex.onboarding.application.ai.DraftedMessage;
import com.ridex.onboarding.application.ai.ReviewAssistantService;
import com.ridex.onboarding.application.ai.ReviewBrief;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Admin-only assistance and operations: AI review brief, message drafting, funnel metrics, expiry scan. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminInsightsController {
    private final ReviewAssistantService assistant;
    private final FunnelMetricsService funnel;
    private final DocumentExpiryService expiry;

    public AdminInsightsController(ReviewAssistantService assistant, FunnelMetricsService funnel,
                                   DocumentExpiryService expiry) {
        this.assistant = assistant;
        this.funnel = funnel;
        this.expiry = expiry;
    }

    @GetMapping("/applications/{id}/ai-brief")
    public ReviewBrief brief(@RequestHeader(AdminController.ADMIN_HEADER) String adminId, @PathVariable UUID id) {
        AdminController.admin(adminId);
        return assistant.brief(id);
    }

    @PostMapping("/applications/{id}/ai-draft")
    public DraftedMessage draft(@RequestHeader(AdminController.ADMIN_HEADER) String adminId, @PathVariable UUID id,
                                @Valid @RequestBody Requests.DraftRequest r) {
        AdminController.admin(adminId);
        return assistant.draftDriverMessage(id, r.decision(), r.note());
    }

    @GetMapping("/metrics/funnel")
    public FunnelReport funnel(@RequestHeader(AdminController.ADMIN_HEADER) String adminId) {
        AdminController.admin(adminId);
        return funnel.report();
    }

    /** Manual trigger for the daily expiry scan (also runs on a schedule). */
    @PostMapping("/maintenance/expiry-scan")
    public ExpiryScanResult expiryScan(@RequestHeader(AdminController.ADMIN_HEADER) String adminId) {
        AdminController.admin(adminId);
        return expiry.scan();
    }
}
