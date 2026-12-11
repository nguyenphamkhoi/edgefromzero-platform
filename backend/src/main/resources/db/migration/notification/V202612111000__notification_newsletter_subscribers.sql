-- NTF-06: the Newsletter's Subscribers. An address joins through the form with a double opt-in (PENDING until the
-- confirmation link is used, 7 days) or as a Member with their verified address (CONFIRMED at once, Phase 2 plan
-- decision 29). Only the SHA-256 hash of the pending confirmation token is stored. user_id is an id of identity (no
-- foreign key). unsubscribe_token_hash stays unused: unsubscribe tokens live in unsubscribe_tokens (subscriber scope).

CREATE TABLE notification.newsletter_subscribers (
    id                     UUID         NOT NULL,
    email                  VARCHAR(254) NOT NULL,
    user_id                UUID,
    status                 VARCHAR(16)  NOT NULL,
    source                 VARCHAR(8)   NOT NULL,
    confirmed_at           TIMESTAMPTZ,
    unsubscribed_at        TIMESTAMPTZ,
    unsubscribe_token_hash CHAR(64),
    confirm_token_hash     CHAR(64),
    confirm_expires_at     TIMESTAMPTZ,
    version                BIGINT       NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ  NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL,
    created_by             VARCHAR(64)  NOT NULL,
    updated_by             VARCHAR(64)  NOT NULL,
    CONSTRAINT newsletter_subscribers_pk PRIMARY KEY (id),
    CONSTRAINT newsletter_subscribers_email_chk CHECK (email = lower(email) AND email = btrim(email) AND email <> ''),
    CONSTRAINT newsletter_subscribers_status_chk CHECK (status IN ('PENDING', 'CONFIRMED', 'UNSUBSCRIBED')),
    CONSTRAINT newsletter_subscribers_source_chk CHECK (source IN ('form', 'member', 'kit')),
    CONSTRAINT newsletter_subscribers_confirm_chk CHECK (
        (confirm_token_hash IS NULL AND confirm_expires_at IS NULL)
        OR (status = 'PENDING' AND confirm_token_hash IS NOT NULL AND confirm_expires_at IS NOT NULL))
);

CREATE UNIQUE INDEX newsletter_subscribers_email_uq ON notification.newsletter_subscribers (lower(email));
CREATE INDEX newsletter_subscribers_user_idx ON notification.newsletter_subscribers (user_id);
CREATE INDEX newsletter_subscribers_confirm_token_idx ON notification.newsletter_subscribers (confirm_token_hash);
