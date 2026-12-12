-- JRN-15: Shared trades. The anonymised copy of one closed Trade that its owner posted to the forum (ADR 0024,
-- ADR 0032): the journal renders the title and the sanitized body HTML at share time and stores them with the keys of
-- the public image copies; the copy never changes with the Trade. At most one SHARED row per Trade; a re-share after
-- an unshare is a new row (Phase 3 plan decision 28). The row reaches its Trade through the composite foreign key
-- (trade_id, user_id) -> trades (id, user_id) (decision 3); deleting the Trade unshares the share first (code) and
-- then keeps the row without its Trade (ON DELETE SET NULL (trade_id)), so the owner still sees what was posted.

CREATE TABLE journal.shared_trades (
    id          UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    trade_id    UUID,
    projection  JSONB       NOT NULL,
    status      VARCHAR(8)  NOT NULL,
    shared_at   TIMESTAMPTZ NOT NULL,
    unshared_at TIMESTAMPTZ,
    CONSTRAINT shared_trades_pkey PRIMARY KEY (id),
    CONSTRAINT shared_trades_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE SET NULL (trade_id),
    CONSTRAINT shared_trades_status_chk CHECK (status IN ('SHARED', 'UNSHARED')),
    CONSTRAINT shared_trades_unshared_chk CHECK ((status = 'UNSHARED') = (unshared_at IS NOT NULL)),
    CONSTRAINT shared_trades_trade_chk CHECK (status = 'UNSHARED' OR trade_id IS NOT NULL),
    CONSTRAINT shared_trades_projection_chk CHECK (jsonb_typeof(projection) = 'object')
);

CREATE UNIQUE INDEX shared_trades_trade_shared_uq ON journal.shared_trades (trade_id) WHERE status = 'SHARED';
CREATE INDEX shared_trades_user_shared_idx ON journal.shared_trades (user_id, shared_at DESC);
CREATE INDEX shared_trades_trade_idx ON journal.shared_trades (trade_id);

COMMENT ON TABLE journal.shared_trades IS 'JRN-15: the anonymised copy of a Trade posted to the forum, and its status';
