-- User accounts and persistent login sessions

CREATE TABLE user_accounts (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,
    full_name     VARCHAR(100) NOT NULL,
    phone         VARCHAR(15),
    role          VARCHAR(20)  NOT NULL,
    driver_id     UUID,
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_user_accounts_email ON user_accounts (email);

CREATE TABLE auth_sessions (
    token       VARCHAR(128) PRIMARY KEY,
    account_id  UUID         NOT NULL REFERENCES user_accounts (id) ON DELETE CASCADE,
    expires_at  TIMESTAMPTZ  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_auth_sessions_account ON auth_sessions (account_id);
