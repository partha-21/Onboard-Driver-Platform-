package com.ridex.onboarding.application;

import java.util.List;
import java.util.UUID;

public record ExpiryScanResult(int driversScanned, List<UUID> suspended, int warningsSent) { }
