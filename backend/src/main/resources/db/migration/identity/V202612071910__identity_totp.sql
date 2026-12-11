-- Two-factor authentication (IDN-09, ADR 0008). The secret is AES-256-GCM encrypted (12-byte IV first); recovery codes are BCrypt hashes.

CREATE TABLE identity.totp_factors (
    user_id          UUID        NOT NULL,
    secret_encrypted BYTEA       NOT NULL,
    confirmed_at     TIMESTAMPTZ,
    last_used_step   BIGINT,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT totp_factors_pkey PRIMARY KEY (user_id),
    CONSTRAINT totp_factors_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);

CREATE TABLE identity.recovery_codes (
    user_id   UUID         NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    used_at   TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT recovery_codes_pkey PRIMARY KEY (user_id, code_hash),
    CONSTRAINT recovery_codes_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);
