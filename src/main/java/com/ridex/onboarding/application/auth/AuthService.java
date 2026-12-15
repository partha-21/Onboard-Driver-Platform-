package com.ridex.onboarding.application.auth;

import com.ridex.onboarding.application.ConflictException;
import com.ridex.onboarding.application.DriverRepository;
import com.ridex.onboarding.domain.Driver;
import com.ridex.onboarding.domain.ValidationException;
import com.ridex.onboarding.domain.Validators;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Manages database-backed user accounts (DRIVER / ADMIN) and bearer sessions. */
public class AuthService {
    private static final Duration SESSION_TTL = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accounts;
    private final DriverRepository drivers;
    private final Clock clock;

    public AuthService(AccountRepository accounts, DriverRepository drivers, Clock clock) {
        this.accounts = accounts;
        this.drivers = drivers;
        this.clock = clock;
    }

    public AuthResponse signup(String fullName, String email, String phone, String password, AccountRole role) {
        AccountRole targetRole = role == null ? AccountRole.DRIVER : role;
        String cleanName = fullName == null ? "" : fullName.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String normalizedPhone = phone == null || phone.isBlank() ? null : Validators.normalizePhone(phone);

        List<String> errors = new ArrayList<>();
        if (cleanName.length() < 2 || cleanName.length() > 100) {
            errors.add("fullName must be between 2 and 100 characters");
        }
        if (!Validators.isValidEmail(cleanEmail) || cleanEmail.length() > 254) {
            errors.add("email is invalid");
        }
        if (password == null || password.length() < 6) {
            errors.add("password must be at least 6 characters");
        }
        if (targetRole == AccountRole.DRIVER && !Validators.isValidPhone(normalizedPhone)) {
            errors.add("phone must be a valid 10-digit Indian mobile number for driver accounts");
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);

        if (accounts.findAccountByEmail(cleanEmail).isPresent()) {
            throw new ConflictException("An account with this email is already registered");
        }

        Instant now = clock.instant();
        UUID driverId = null;
        if (targetRole == AccountRole.DRIVER) {
            if (drivers.existsByPhone(normalizedPhone)) {
                throw new ConflictException("A driver with this phone number is already registered");
            }
            if (drivers.existsByEmail(cleanEmail)) {
                throw new ConflictException("A driver with this email is already registered");
            }
            Driver driver = Driver.register(UUID.randomUUID(), normalizedPhone, cleanEmail, now);
            drivers.save(driver);
            driverId = driver.id();
        }

        UserAccount account = new UserAccount(
                UUID.randomUUID(), cleanEmail, cleanName, normalizedPhone,
                targetRole, driverId, PasswordHasher.hash(password), now
        );
        accounts.saveAccount(account);
        return createSession(account, now);
    }

    public AuthResponse login(String email, String password) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (cleanEmail.isBlank() || password == null || password.isBlank()) {
            throw new ValidationException("email and password are required");
        }
        UserAccount account = accounts.findAccountByEmail(cleanEmail)
                .filter(a -> PasswordHasher.verify(password, a.passwordHash()))
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        Instant now = clock.instant();
        ensureDriverExists(account, now);
        return createSession(account, now);
    }

    public AuthResponse authenticate(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Missing authentication token");
        }
        AuthSession session = accounts.findSessionByToken(token.trim())
                .orElseThrow(() -> new UnauthorizedException("Session is invalid or expired"));
        Instant now = clock.instant();
        if (!session.expiresAt().isAfter(now)) {
            accounts.deleteSession(session.token());
            throw new UnauthorizedException("Session has expired");
        }
        UserAccount account = accounts.findAccountById(session.accountId())
                .orElseThrow(() -> new UnauthorizedException("Account no longer exists"));
        ensureDriverExists(account, now);
        return toResponse(session.token(), account, session.expiresAt());
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            accounts.deleteSession(token.trim());
        }
    }

    private void ensureDriverExists(UserAccount account, Instant now) {
        if (account.role() == AccountRole.DRIVER && account.driverId() != null
                && drivers.findById(account.driverId()).isEmpty()
                && account.phone() != null) {
            Driver restored = Driver.register(account.driverId(), account.phone(), account.email(), now);
            drivers.save(restored);
        }
    }

    private AuthResponse createSession(UserAccount account, Instant now) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant expiresAt = now.plus(SESSION_TTL);
        accounts.saveSession(new AuthSession(token, account.id(), expiresAt, now));
        return toResponse(token, account, expiresAt);
    }

    private static AuthResponse toResponse(String token, UserAccount a, Instant expiresAt) {
        return new AuthResponse(token, a.id(), a.email(), a.fullName(), a.phone(), a.role(), a.driverId(), expiresAt);
    }
}
