-- NTF-02: queued and sent emails, and the count of emails sent per UTC day (the daily cap).

CREATE TABLE notification.email_deliveries (
    id              UUID         NOT NULL,
    to_address      VARCHAR(254) NOT NULL,
    user_id         UUID,
    template_code   VARCHAR(64)  NOT NULL,
    variables       JSONB,
    sensitive       BOOLEAN      NOT NULL DEFAULT FALSE,
    priority        VARCHAR(16)  NOT NULL,
    status          VARCHAR(16)  NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL,
    last_error      VARCHAR(255),
    sent_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT email_deliveries_pk PRIMARY KEY (id),
    CONSTRAINT email_deliveries_priority_chk CHECK (priority IN ('ACCOUNT', 'NOTIFICATION', 'DIGEST', 'NEWSLETTER')),
    CONSTRAINT email_deliveries_status_chk CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'DISCARDED')),
    CONSTRAINT email_deliveries_sensitive_chk CHECK (NOT sensitive OR variables IS NULL)
);

CREATE INDEX email_deliveries_due_idx ON notification.email_deliveries (status, priority, next_attempt_at);
CREATE INDEX email_deliveries_user_idx ON notification.email_deliveries (user_id);

CREATE TABLE notification.daily_mail_count (
    day  DATE NOT NULL,
    sent INT  NOT NULL DEFAULT 0,
    CONSTRAINT daily_mail_count_pk PRIMARY KEY (day)
);
