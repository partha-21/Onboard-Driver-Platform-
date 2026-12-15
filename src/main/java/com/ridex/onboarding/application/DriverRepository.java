package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port. Implementations must enforce optimistic locking and uniqueness atomically on save. */
public interface DriverRepository {
    /** @throws ConcurrentUpdateException if the stored version differs from the driver's version
     *  @throws ConflictException on duplicate phone, email or vehicle registration */
    Driver save(Driver driver);

    Optional<Driver> findById(UUID id);

    boolean existsByPhone(String phone);

    boolean existsByEmail(String email);

    boolean vehicleRegistrationInUse(String registrationNumber);

    List<Driver> findByStatus(OnboardingStatus status);

    List<Driver> findAll();
}
