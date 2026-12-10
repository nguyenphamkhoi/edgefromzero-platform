-- Data exports (IDN-12): one row per request; the ZIP is private storage, reachable only with the single-use token.

CREATE TABLE identity.data_exports (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    user_id    UUID         NOT NULL,
    status     VARCHAR(16)  NOT NULL,
    file_key   VARCHAR(255),
    ready_at   TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    CONSTRAINT data_exports_pkey PRIMARY KEY (id),
    CONSTRAINT data_exports_status_chk CHECK (status IN ('REQUESTED', 'READY', 'EXPIRED', 'FAILED')),
    CONSTRAINT data_exports_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);

CREATE INDEX data_exports_user_idx ON identity.data_exports (user_id, created_at DESC);
