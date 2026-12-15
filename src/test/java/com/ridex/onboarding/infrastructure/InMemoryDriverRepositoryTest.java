package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ConcurrentUpdateException;
import com.ridex.onboarding.application.ConflictException;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.OnboardingStatus;
import com.ridex.onboarding.domain.VehicleType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.ridex.onboarding.support.TestData.*;
import static org.junit.jupiter.api.Assertions.*;

class InMemoryDriverRepositoryTest {
    private InMemoryDriverRepository repo;

    @BeforeEach
    void setUp() {
        repo = new InMemoryDriverRepository();
    }

    @Test
    void saveBumpsVersionAndReturnsIndependentSnapshots() {
        Driver d = registered();
        repo.save(d);
        assertEquals(1, d.version());

        Driver loaded = repo.findById(d.id()).orElseThrow();
        assertNotSame(d, loaded);
        loaded.completeProfile("Arun", "Coimbatore", LICENCE, TODAY.plusYears(1), TODAY, NOW);
        assertEquals(OnboardingStatus.REGISTERED, repo.findById(d.id()).orElseThrow().status());
    }

    @Test
    void staleWriteIsRejectedWithConcurrentUpdateException() {
        repo.save(registered());
        UUID id = repo.findByStatus(OnboardingStatus.REGISTERED).get(0).id();

        Driver adminA = repo.findById(id).orElseThrow();
        Driver adminB = repo.findById(id).orElseThrow();
        adminA.completeProfile("Asha", "Chennai", LICENCE, TODAY.plusYears(1), TODAY, NOW);
        adminB.completeProfile("Bala", "Madurai", LICENCE, TODAY.plusYears(1), TODAY, NOW);

        repo.save(adminA);
        assertThrows(ConcurrentUpdateException.class, () -> repo.save(adminB));
        assertEquals("Asha", repo.findById(id).orElseThrow().fullName());
    }

    @Test
    void duplicatePhoneOrEmailIsRejectedOnInsert() {
        repo.save(registered());
        assertThrows(ConflictException.class, () -> repo.save(registered()));
    }

    @Test
    void sameVehicleCannotBelongToTwoDrivers() {
        Driver first = profileCompleted();
        first.addVehicle(VehicleType.BIKE, "TN38AB1234", null);
        repo.save(first);

        Driver second = com.ridex.onboarding.domain.Driver.register(UUID.randomUUID(), "9123456780", "b@example.com", NOW);
        second.completeProfile("Bala", "Chennai", LICENCE, TODAY.plusYears(1), TODAY, NOW);
        second.addVehicle(VehicleType.BIKE, "TN38AB1234", null);
        assertThrows(ConflictException.class, () -> repo.save(second));
    }
}
