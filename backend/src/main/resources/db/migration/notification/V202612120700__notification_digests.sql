-- NTF-05: a Member's digest frequency and the idempotency of the digest job. user_id is an identity id (no foreign
-- key, ADR 0031). A Member without a digest_settings row gets the weekly digest. One digest_runs row per Member,
-- period and run date, inserted with the digest's email delivery: a rerun or a second instance finds it and sends
-- nothing twice.

CREATE TABLE notification.digest_settings (
    user_id    UUID        NOT NULL,
    frequency  VARCHAR(8)  NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT digest_settings_pk PRIMARY KEY (user_id),
    CONSTRAINT digest_settings_frequency_chk CHECK (frequency IN ('DAILY', 'WEEKLY'))
);

-- The daily run pages over the DAILY rows by user_id.
CREATE INDEX digest_settings_daily_idx ON notification.digest_settings (user_id) WHERE frequency = 'DAILY';

CREATE TABLE notification.digest_runs (
    user_id      UUID        NOT NULL,
    period       VARCHAR(8)  NOT NULL,
    period_start DATE        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    CONSTRAINT digest_runs_pk PRIMARY KEY (user_id, period, period_start),
    CONSTRAINT digest_runs_period_chk CHECK (period IN ('DAILY', 'WEEKLY'))
);
