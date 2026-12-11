-- JRN-03: MT5 report imports. One import_batches row per real import (a dry run writes nothing); the uploaded file is not
-- stored, only the per-row outcome in report (line, position id, outcome, reason). Every row is the owner's (user_id) and
-- every statement filters on it (ADR 0024). A batch points at the owner's account through the composite foreign key
-- (account_id, user_id); it goes with the account when the account is deleted (an account can only be deleted without
-- Trades, decision 34). A Trade created by an import points at its batch through (import_batch_id, user_id); undo
-- (decision 15) deletes exactly those Trades. The partial unique index trades_account_position_uq makes a position id
-- unique per account, so a second import of the same position updates it instead of creating a duplicate (decision 13).

CREATE TABLE journal.import_batches (
    id            UUID          NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,
    created_by    VARCHAR(64)   NOT NULL,
    updated_by    VARCHAR(64)   NOT NULL,
    user_id       UUID          NOT NULL,
    account_id    UUID          NOT NULL,
    format        VARCHAR(8)    NOT NULL,
    file_name     VARCHAR(200)  NOT NULL,
    created_count INT           NOT NULL,
    updated_count INT           NOT NULL,
    refused_count INT           NOT NULL,
    report        JSONB         NOT NULL,
    undone_at     TIMESTAMPTZ,
    CONSTRAINT import_batches_pkey PRIMARY KEY (id),
    CONSTRAINT import_batches_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT import_batches_account_fk FOREIGN KEY (account_id, user_id)
        REFERENCES journal.trading_accounts (id, user_id) ON DELETE CASCADE,
    CONSTRAINT import_batches_format_chk CHECK (format IN ('MT5_HTML', 'CSV')),
    CONSTRAINT import_batches_file_name_chk CHECK (char_length(file_name) BETWEEN 1 AND 200),
    CONSTRAINT import_batches_counts_chk CHECK (created_count >= 0 AND updated_count >= 0 AND refused_count >= 0),
    CONSTRAINT import_batches_report_chk CHECK (jsonb_typeof(report) = 'array')
);

-- The list: the owner's batches newest first, optionally of one account.
CREATE INDEX import_batches_user_created_idx ON journal.import_batches (user_id, created_at DESC);
CREATE INDEX import_batches_account_idx ON journal.import_batches (account_id);

-- A batch deleted with its account leaves a Trade moved to another account by its owner without a batch.
ALTER TABLE journal.trades
    ADD CONSTRAINT trades_import_batch_fk FOREIGN KEY (import_batch_id, user_id)
        REFERENCES journal.import_batches (id, user_id) ON DELETE SET NULL (import_batch_id);

CREATE UNIQUE INDEX trades_account_position_uq ON journal.trades (account_id, external_position_id)
    WHERE external_position_id IS NOT NULL;

CREATE INDEX trades_import_batch_idx ON journal.trades (import_batch_id) WHERE import_batch_id IS NOT NULL;

COMMENT ON TABLE journal.import_batches IS 'JRN-03: a Member''s MT5 report imports; the file itself is not stored';
