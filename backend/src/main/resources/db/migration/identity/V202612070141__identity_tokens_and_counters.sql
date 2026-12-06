-- Single-use tokens (hash only) and attempt counters (IDN-01, ADR 0006).

CREATE TABLE identity.one_time_tokens (
    token_hash CHAR(64)    NOT NULL,
    purpose    VARCHAR(24) NOT NULL,
    user_id    UUID        NOT NULL,
    data       JSONB,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT one_time_tokens_pkey PRIMARY KEY (token_hash),
    CONSTRAINT one_time_tokens_purpose_chk CHECK (purpose IN
        ('VERIFY_EMAIL', 'RESET_PASSWORD', 'CHANGE_EMAIL', 'MFA_TICKET', 'EXPORT_DOWNLOAD', 'INVITATION')),
    CONSTRAINT one_time_tokens_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);

CREATE INDEX one_time_tokens_user_idx ON identity.one_time_tokens (user_id);

CREATE TABLE identity.attempt_counters (
    key          VARCHAR(200) NOT NULL,
    window_start TIMESTAMPTZ  NOT NULL,
    count        INTEGER      NOT NULL,
    CONSTRAINT attempt_counters_pkey PRIMARY KEY (key)
);
