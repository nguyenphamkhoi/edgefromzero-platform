-- NTF-04: a Member's channel per notification type, the one-click unsubscribe tokens (ADR 0030 as amended) and the
-- unsubscribe scope of an email delivery (Phase 2 plan decision 41). user_id and subscriber_id are ids of other tables
-- or modules (no foreign key). A type without a row uses the default in code (Phase 2 plan decision 10).

CREATE TABLE notification.preferences (
    user_id    UUID        NOT NULL,
    type       VARCHAR(32) NOT NULL,
    channel    VARCHAR(8)  NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT preferences_pk PRIMARY KEY (user_id, type),
    CONSTRAINT preferences_channel_chk CHECK (channel IN ('IN_APP', 'EMAIL', 'DIGEST', 'OFF'))
);

-- Only the SHA-256 hash of a token is stored; the raw token exists only in the email it was issued for. A token names
-- a Member and a notification type (or DIGEST), or a newsletter subscriber. No expiry, never consumed.
CREATE TABLE notification.unsubscribe_tokens (
    token_hash    CHAR(64)    NOT NULL,
    user_id       UUID,
    type          VARCHAR(32),
    subscriber_id UUID,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT unsubscribe_tokens_pk PRIMARY KEY (token_hash),
    CONSTRAINT unsubscribe_tokens_scope_chk CHECK (
        (user_id IS NOT NULL AND type IS NOT NULL AND subscriber_id IS NULL)
        OR (user_id IS NULL AND type IS NULL AND subscriber_id IS NOT NULL))
);

CREATE INDEX unsubscribe_tokens_user_idx ON notification.unsubscribe_tokens (user_id);
CREATE INDEX unsubscribe_tokens_subscriber_idx ON notification.unsubscribe_tokens (subscriber_id);

-- Additive (expand only): the previous image writes neither column, and NULL means "no unsubscribe headers". A type or
-- DIGEST scope needs the delivery's user_id, NEWSLETTER needs the subscriber id; an ACCOUNT email never has a scope.
ALTER TABLE notification.email_deliveries
    ADD COLUMN unsubscribe_type          VARCHAR(32),
    ADD COLUMN unsubscribe_subscriber_id UUID,
    ADD CONSTRAINT email_deliveries_unsubscribe_chk CHECK (
        (unsubscribe_type IS NULL AND unsubscribe_subscriber_id IS NULL)
        OR (unsubscribe_type = 'NEWSLETTER' AND unsubscribe_subscriber_id IS NOT NULL AND priority <> 'ACCOUNT')
        OR (unsubscribe_type <> 'NEWSLETTER' AND unsubscribe_subscriber_id IS NULL AND user_id IS NOT NULL
            AND priority <> 'ACCOUNT'));
