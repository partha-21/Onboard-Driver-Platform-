-- Driver onboarding schema (PostgreSQL)

CREATE TABLE drivers (
    id              UUID         PRIMARY KEY,
    phone           VARCHAR(15)  NOT NULL UNIQUE,
    email           VARCHAR(254) NOT NULL UNIQUE,
    full_name       VARCHAR(100),
    city            VARCHAR(100),
    licence_number  VARCHAR(255),              -- AES-GCM ciphertext, never plaintext
    licence_expiry  DATE,
    status          VARCHAR(30)  NOT NULL,
    check_outcome   VARCHAR(20),
    check_detail    VARCHAR(300),
    version         BIGINT       NOT NULL,     -- optimistic lock
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_drivers_status ON drivers (status);

CREATE TABLE documents (
    id           UUID         PRIMARY KEY,
    driver_id    UUID         NOT NULL REFERENCES drivers (id) ON DELETE CASCADE,
    type         VARCHAR(30)  NOT NULL,
    file_ref     VARCHAR(500) NOT NULL,
    expiry_date  DATE,
    version      INT          NOT NULL,
    status       VARCHAR(20)  NOT NULL,
    uploaded_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_documents_driver ON documents (driver_id);

CREATE TABLE vehicles (
    id                   UUID        PRIMARY KEY,
    driver_id            UUID        NOT NULL REFERENCES drivers (id) ON DELETE CASCADE,
    type                 VARCHAR(10) NOT NULL,
    registration_number  VARCHAR(15) NOT NULL UNIQUE,
    model                VARCHAR(100)
);
CREATE INDEX idx_vehicles_driver ON vehicles (driver_id);

-- Append-only audit trail: (driver_id, seq) makes re-saves idempotent.
CREATE TABLE status_history (
    driver_id    UUID         NOT NULL REFERENCES drivers (id) ON DELETE CASCADE,
    seq          INT          NOT NULL,
    from_status  VARCHAR(30),
    to_status    VARCHAR(30)  NOT NULL,
    actor        VARCHAR(100) NOT NULL,
    reason       TEXT,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (driver_id, seq)
);
