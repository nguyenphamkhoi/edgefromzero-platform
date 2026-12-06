-- Accounts, roles and password credentials (IDN-01). email and handle are NULL only on a DELETED (anonymised) account.

CREATE TABLE identity.users (
    id                   UUID          NOT NULL,
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    created_by           VARCHAR(64)   NOT NULL,
    updated_by           VARCHAR(64)   NOT NULL,
    version              BIGINT        NOT NULL DEFAULT 0,
    email                VARCHAR(254),
    handle               VARCHAR(20),
    display_name         VARCHAR(50)   NOT NULL,
    status               VARCHAR(24)   NOT NULL,
    email_verified_at    TIMESTAMPTZ,
    bio                  VARCHAR(300),
    website_url          VARCHAR(255),
    avatar_key           VARCHAR(255),
    time_zone            VARCHAR(64),
    trust_level          SMALLINT      NOT NULL DEFAULT 0,
    trust_level_locked   BOOLEAN       NOT NULL DEFAULT FALSE,
    handle_changed_at    TIMESTAMPTZ,
    last_login_at        TIMESTAMPTZ,
    deletion_due_at      TIMESTAMPTZ,
    CONSTRAINT users_pkey PRIMARY KEY (id),
    CONSTRAINT users_status_chk CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DELETION_SCHEDULED', 'DELETED')),
    CONSTRAINT users_live_chk CHECK (status = 'DELETED' OR (email IS NOT NULL AND handle IS NOT NULL)),
    CONSTRAINT users_trust_level_chk CHECK (trust_level BETWEEN 0 AND 3)
);

CREATE UNIQUE INDEX users_email_live_uq ON identity.users (email) WHERE status <> 'DELETED';
CREATE UNIQUE INDEX users_handle_live_uq ON identity.users (handle) WHERE status <> 'DELETED';

CREATE TABLE identity.user_roles (
    user_id    UUID         NOT NULL,
    role       VARCHAR(16)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT user_roles_pkey PRIMARY KEY (user_id, role),
    CONSTRAINT user_roles_role_chk CHECK (role IN ('ADMIN', 'MODERATOR', 'AUTHOR', 'MEMBER')),
    CONSTRAINT user_roles_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);

CREATE TABLE identity.credentials (
    user_id       UUID         NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    changed_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT credentials_pkey PRIMARY KEY (user_id),
    CONSTRAINT credentials_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id)
);
