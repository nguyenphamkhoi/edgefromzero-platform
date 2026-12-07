-- Sessions and refresh tokens (IDN-03, ADR 0006). A session is a refresh-token family; only SHA-256 hashes of tokens are stored.

CREATE TABLE identity.sessions (
    id           UUID         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    user_id      UUID         NOT NULL,
    user_agent   VARCHAR(255),
    ip           VARCHAR(45),
    last_used_at TIMESTAMPTZ  NOT NULL,
    revoked_at   TIMESTAMPTZ,
    mfa_passed   BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT sessions_pkey PRIMARY KEY (id),
    CONSTRAINT sessions_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);

CREATE INDEX sessions_user_idx ON identity.sessions (user_id);

CREATE TABLE identity.refresh_tokens (
    token_hash       CHAR(64)    NOT NULL,
    session_id       UUID        NOT NULL,
    issued_at        TIMESTAMPTZ NOT NULL,
    expires_at       TIMESTAMPTZ NOT NULL,
    used_at          TIMESTAMPTZ,
    replaced_by_hash CHAR(64),
    CONSTRAINT refresh_tokens_pkey PRIMARY KEY (token_hash),
    CONSTRAINT refresh_tokens_session_fk FOREIGN KEY (session_id) REFERENCES identity.sessions (id)
);

CREATE INDEX refresh_tokens_session_idx ON identity.refresh_tokens (session_id);
