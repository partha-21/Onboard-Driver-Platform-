package com.ridex.onboarding.domain;

import java.util.UUID;

public record Vehicle(UUID id, VehicleType type, String registrationNumber, String model) { }
