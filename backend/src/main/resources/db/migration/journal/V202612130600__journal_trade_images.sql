-- JRN-06: Trade images (screenshots) and the per-member storage usage of the journal (Phase 3 plan decision 19).
-- An image is either an uploaded file (file_key under private/journal/, re-encoded by ImageProcessor, served only to its
-- owner by the app) or a TradingView snapshot link (external_url, never fetched). The rows cascade with their Trade; the
-- files are deleted by the code that deletes (after the commit), which also subtracts the bytes from storage_usage.

CREATE TABLE journal.trade_images (
    id           UUID          NOT NULL,
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL,
    created_by   VARCHAR(64)   NOT NULL,
    updated_by   VARCHAR(64)   NOT NULL,
    user_id      UUID          NOT NULL,
    trade_id     UUID          NOT NULL,
    stage        VARCHAR(12)   NOT NULL,
    file_key     VARCHAR(200),
    external_url VARCHAR(200),
    bytes        BIGINT        NOT NULL DEFAULT 0,
    width        INT,
    height       INT,
    caption      VARCHAR(200),
    CONSTRAINT trade_images_pkey PRIMARY KEY (id),
    CONSTRAINT trade_images_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_images_file_key_uq UNIQUE (file_key),
    CONSTRAINT trade_images_source_chk CHECK ((file_key IS NULL) <> (external_url IS NULL)),
    CONSTRAINT trade_images_stage_chk CHECK (stage IN ('BEFORE_ENTRY', 'AT_ENTRY', 'AT_EXIT', 'REVIEW')),
    CONSTRAINT trade_images_file_key_chk CHECK (file_key IS NULL OR file_key LIKE 'private/journal/%'),
    CONSTRAINT trade_images_bytes_chk CHECK (bytes >= 0 AND (file_key IS NOT NULL OR bytes = 0)),
    CONSTRAINT trade_images_size_chk CHECK (
        (file_key IS NULL AND width IS NULL AND height IS NULL)
        OR (file_key IS NOT NULL AND width > 0 AND height > 0))
);

CREATE INDEX trade_images_trade_idx ON journal.trade_images (trade_id);
CREATE INDEX trade_images_user_idx ON journal.trade_images (user_id);

-- The bytes of a member's stored image files; changed only by one conditional UPDATE per write (against the quota) and
-- per delete, so two parallel uploads near the limit cannot both pass. The row is created on first use.
CREATE TABLE journal.storage_usage (
    user_id    UUID        NOT NULL,
    bytes      BIGINT      NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT storage_usage_pkey PRIMARY KEY (user_id),
    CONSTRAINT storage_usage_bytes_chk CHECK (bytes >= 0)
);

COMMENT ON TABLE journal.trade_images IS 'JRN-06: a Trade''s screenshots (private files) and TradingView links';
COMMENT ON TABLE journal.storage_usage IS 'JRN-06: bytes of journal image files per member, checked against the quota';
