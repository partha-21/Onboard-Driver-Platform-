package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.DocumentExpiryService;
import com.ridex.onboarding.application.ExpiryScanResult;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the expiry scan on a schedule (default 02:00 IST daily). Single-node: add a lock if scaled out. */
public class ExpiryScanScheduler {
    private static final System.Logger LOG = System.getLogger(ExpiryScanScheduler.class.getName());
    private final DocumentExpiryService service;

    public ExpiryScanScheduler(DocumentExpiryService service) {
        this.service = service;
    }

    @Scheduled(cron = "${onboarding.expiry-scan.cron:0 0 2 * * *}", zone = "Asia/Kolkata")
    public void run() {
        try {
            ExpiryScanResult r = service.scan();
            LOG.log(System.Logger.Level.INFO, "Expiry scan: scanned={0} suspended={1} warnings={2}",
                    r.driversScanned(), r.suspended().size(), r.warningsSent());
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.ERROR, "Expiry scan failed", ex);
        }
    }
}
