-- Bans and mutes (IDN-16). A ban is not a users.status: the active sanction is the only source of the ban state, so an
-- expired ban needs no job. Active = lifted_at IS NULL AND (until IS NULL OR until > now).

CREATE TABLE identity.sanctions (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    user_id    UUID         NOT NULL,
    kind       VARCHAR(8)   NOT NULL,
    reason     VARCHAR(500) NOT NULL,
    until      TIMESTAMPTZ,
    lifted_at  TIMESTAMPTZ,
    lifted_by  VARCHAR(64),
    issued_by  VARCHAR(64)  NOT NULL,
    CONSTRAINT sanctions_pkey PRIMARY KEY (id),
    CONSTRAINT sanctions_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id),
    CONSTRAINT sanctions_kind_chk CHECK (kind IN ('BAN', 'MUTE')),
    CONSTRAINT sanctions_mute_until_chk CHECK (kind <> 'MUTE' OR until IS NOT NULL),
    CONSTRAINT sanctions_lifted_chk CHECK ((lifted_at IS NULL) = (lifted_by IS NULL))
);

CREATE UNIQUE INDEX sanctions_active_uq ON identity.sanctions (user_id, kind) WHERE lifted_at IS NULL;
CREATE INDEX sanctions_user_idx ON identity.sanctions (user_id);
