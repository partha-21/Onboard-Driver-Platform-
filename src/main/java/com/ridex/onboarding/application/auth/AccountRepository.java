package com.ridex.onboarding.application.auth;

import java.util.Optional;
import java.util.UUID;

public interface AccountRepository {
    void saveAccount(UserAccount account);

    Optional<UserAccount> findAccountByEmail(String email);

    Optional<UserAccount> findAccountById(UUID id);

    void saveSession(AuthSession session);

    Optional<AuthSession> findSessionByToken(String token);

    void deleteSession(String token);
}
