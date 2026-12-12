-- Forum Reports (FRM-12): a Member's request that Moderators look at a Thread, a Reply or a Member. One open Report per
-- reporter and target (partial unique index reports_open_uq, translated by name into REPORT_ALREADY_OPEN). A Report
-- decision closes every open Report of its target with one conditional UPDATE (status OPEN -> UPHELD or DISMISSED).
-- target_id names a Thread, a Reply (this schema) or an identity account; reporter_id and decided_by are identity
-- accounts (another module): no foreign keys. hid_target marks the Report whose arrival hid the target, so a dismissal
-- restores it.

CREATE TABLE forum.reports (
    id          UUID         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    created_by  VARCHAR(64)  NOT NULL,
    updated_by  VARCHAR(64)  NOT NULL,
    target_type VARCHAR(16)  NOT NULL,
    target_id   UUID         NOT NULL,
    reporter_id UUID         NOT NULL,
    reason      VARCHAR(16)  NOT NULL,
    text        VARCHAR(500),
    status      VARCHAR(16)  NOT NULL DEFAULT 'OPEN',
    decided_by  UUID,
    decided_at  TIMESTAMPTZ,
    decision    VARCHAR(16),
    hid_target  BOOLEAN      NOT NULL DEFAULT false,
    CONSTRAINT reports_pkey PRIMARY KEY (id),
    CONSTRAINT reports_target_type_chk CHECK (target_type IN ('THREAD', 'REPLY', 'MEMBER')),
    CONSTRAINT reports_reason_chk CHECK (reason IN ('SPAM', 'ABUSE', 'OFF_TOPIC', 'OTHER')),
    CONSTRAINT reports_text_chk CHECK (text IS NULL OR char_length(btrim(text)) BETWEEN 1 AND 500),
    CONSTRAINT reports_other_text_chk CHECK (reason <> 'OTHER' OR text IS NOT NULL),
    CONSTRAINT reports_status_chk CHECK (status IN ('OPEN', 'UPHELD', 'DISMISSED')),
    CONSTRAINT reports_decision_chk CHECK (decision IS NULL OR decision IN ('DISMISS', 'HIDE', 'DELETE', 'MUTE_AUTHOR')),
    CONSTRAINT reports_decided_chk CHECK (
        (status = 'OPEN' AND decided_by IS NULL AND decided_at IS NULL AND decision IS NULL)
        OR (status <> 'OPEN' AND decided_by IS NOT NULL AND decided_at IS NOT NULL AND decision IS NOT NULL))
);

-- One open Report per reporter and target; decided ones stay as history.
CREATE UNIQUE INDEX reports_open_uq ON forum.reports (target_type, target_id, reporter_id) WHERE status = 'OPEN';
-- The Moderation queue (open Reports, oldest first).
CREATE INDEX reports_status_idx ON forum.reports (status, created_at);
-- A target's Reports: the automatic hide's count, a decision, the queue item.
CREATE INDEX reports_target_idx ON forum.reports (target_type, target_id);
-- A Member's own Reports: the hourly limit, the data export and the account deletion.
CREATE INDEX reports_reporter_idx ON forum.reports (reporter_id, created_at);
