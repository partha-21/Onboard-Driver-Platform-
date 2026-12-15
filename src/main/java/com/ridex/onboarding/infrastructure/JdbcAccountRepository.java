package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.ConflictException;
import com.ridex.onboarding.application.auth.AccountRepository;
import com.ridex.onboarding.application.auth.AccountRole;
import com.ridex.onboarding.application.auth.AuthSession;
import com.ridex.onboarding.application.auth.UserAccount;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

/** JDBC adapter for user_accounts and auth_sessions (works with both H2 and PostgreSQL). */
public class JdbcAccountRepository implements AccountRepository {
    private final JdbcTemplate jdbc;

    public JdbcAccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Creates tables automatically when running against the embedded H2 database. */
    public void initSchema() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS user_accounts (
                    id            UUID         PRIMARY KEY,
                    email         VARCHAR(254) NOT NULL UNIQUE,
                    full_name     VARCHAR(100) NOT NULL,
                    phone         VARCHAR(15),
                    role          VARCHAR(20)  NOT NULL,
                    driver_id     UUID,
                    password_hash VARCHAR(255) NOT NULL,
                    created_at    TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS auth_sessions (
                    token       VARCHAR(128) PRIMARY KEY,
                    account_id  UUID         NOT NULL REFERENCES user_accounts (id) ON DELETE CASCADE,
                    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
                    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
                )""");
    }

    @Override
    public void saveAccount(UserAccount a) {
        try {
            jdbc.update("""
                    INSERT INTO user_accounts (id, email, full_name, phone, role, driver_id, password_hash, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    a.id(), a.email(), a.fullName(), a.phone(), a.role().name(), a.driverId(),
                    a.passwordHash(), Timestamp.from(a.createdAt()));
        } catch (DuplicateKeyException ex) {
            throw new ConflictException("An account with this email is already registered");
        }
    }

    @Override
    public Optional<UserAccount> findAccountByEmail(String email) {
        return jdbc.query("SELECT * FROM user_accounts WHERE email = ?", (rs, i) -> mapAccount(rs), email)
                .stream().findFirst();
    }

    @Override
    public Optional<UserAccount> findAccountById(UUID id) {
        return jdbc.query("SELECT * FROM user_accounts WHERE id = ?", (rs, i) -> mapAccount(rs), id)
                .stream().findFirst();
    }

    @Override
    public void saveSession(AuthSession s) {
        jdbc.update("""
                INSERT INTO auth_sessions (token, account_id, expires_at, created_at)
                VALUES (?, ?, ?, ?)""",
                s.token(), s.accountId(), Timestamp.from(s.expiresAt()), Timestamp.from(s.createdAt()));
    }

    @Override
    public Optional<AuthSession> findSessionByToken(String token) {
        return jdbc.query("SELECT * FROM auth_sessions WHERE token = ?",
                (rs, i) -> new AuthSession(
                        rs.getString("token"),
                        rs.getObject("account_id", UUID.class),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant()),
                token).stream().findFirst();
    }

    @Override
    public void deleteSession(String token) {
        jdbc.update("DELETE FROM auth_sessions WHERE token = ?", token);
    }

    private static UserAccount mapAccount(ResultSet rs) throws SQLException {
        return new UserAccount(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("full_name"),
                rs.getString("phone"),
                AccountRole.valueOf(rs.getString("role")),
                rs.getObject("driver_id", UUID.class),
                rs.getString("password_hash"),
                rs.getTimestamp("created_at").toInstant()
        );
    }
}
