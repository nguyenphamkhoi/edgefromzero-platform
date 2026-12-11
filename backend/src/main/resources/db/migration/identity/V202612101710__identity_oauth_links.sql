-- Linked provider logins (IDN-08, ADR 0007). One row per (provider, subject); an account can link several providers.
-- email_at_link is the address the provider verified when the link was made (personal data: exported, deleted with the account).

CREATE TABLE identity.oauth_links (
    id            UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    created_by    VARCHAR(64)  NOT NULL,
    updated_by    VARCHAR(64)  NOT NULL,
    user_id       UUID         NOT NULL,
    provider      VARCHAR(16)  NOT NULL,
    subject       VARCHAR(255) NOT NULL,
    email_at_link VARCHAR(254) NOT NULL,
    CONSTRAINT oauth_links_pkey PRIMARY KEY (id),
    CONSTRAINT oauth_links_provider_chk CHECK (provider IN ('google', 'github', 'fake')),
    CONSTRAINT oauth_links_user_fk FOREIGN KEY (user_id) REFERENCES identity.users (id),
    CONSTRAINT oauth_links_provider_subject_uq UNIQUE (provider, subject)
);

CREATE INDEX oauth_links_user_idx ON identity.oauth_links (user_id);
