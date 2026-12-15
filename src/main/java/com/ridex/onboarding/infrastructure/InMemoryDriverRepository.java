package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ConcurrentUpdateException;
import com.ridex.onboarding.application.ConflictException;
import com.ridex.onboarding.application.DriverRepository;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.Vehicle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Thread-safe in-memory adapter. Stores snapshots, so optimistic locking behaves exactly
 * like a database adapter would (version check on save). Swap for a JPA adapter later.
 */
public class InMemoryDriverRepository implements DriverRepository {
    private final Map<UUID, Driver> store = new HashMap<>();

    @Override
    public synchronized Driver save(Driver driver) {
        Driver current = store.get(driver.id());
        if (current == null) {
            if (existsByPhone(driver.phone())) throw new ConflictException("phone already registered");
            if (existsByEmail(driver.email())) throw new ConflictException("email already registered");
        } else if (current.version() != driver.version()) {
            throw new ConcurrentUpdateException("Driver " + driver.id()
                    + " was modified by someone else; reload and retry");
        }
        for (Vehicle v : driver.vehicles()) {
            boolean takenByOther = store.values().stream()
                    .filter(o -> !o.id().equals(driver.id()))
                    .flatMap(o -> o.vehicles().stream())
                    .anyMatch(ov -> ov.registrationNumber().equals(v.registrationNumber()));
            if (takenByOther) throw new ConflictException("vehicle " + v.registrationNumber() + " already registered");
        }
        driver.assignVersion(driver.version() + 1);
        store.put(driver.id(), driver.copy());
        return driver;
    }

    @Override
    public synchronized Optional<Driver> findById(UUID id) {
        return Optional.ofNullable(store.get(id)).map(Driver::copy);
    }

    @Override
    public synchronized boolean existsByPhone(String phone) {
        return store.values().stream().anyMatch(d -> d.phone().equals(phone));
    }

    @Override
    public synchronized boolean existsByEmail(String email) {
        return store.values().stream().anyMatch(d -> d.email().equals(email));
    }

    @Override
    public synchronized boolean vehicleRegistrationInUse(String registrationNumber) {
        return store.values().stream().flatMap(d -> d.vehicles().stream())
                .anyMatch(v -> v.registrationNumber().equals(registrationNumber));
    }

    @Override
    public synchronized List<Driver> findByStatus(OnboardingStatus status) {
        return store.values().stream().filter(d -> d.status() == status).map(Driver::copy).toList();
    }

    @Override
    public synchronized List<Driver> findAll() {
        return store.values().stream().map(Driver::copy).toList();
    }
}
