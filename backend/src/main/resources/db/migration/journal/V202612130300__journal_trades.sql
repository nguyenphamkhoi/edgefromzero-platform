-- JRN-02: Trades with their partial Exits and Tags. Every row is the owner's (user_id) and every statement filters on it
-- (ADR 0024). A Trade points at the owner's account, Instrument and Setup through composite foreign keys with user_id
-- (Phase 3 plan decision 3), so it can never point at another member's row; the names trades_account_fk,
-- trades_instrument_fk and trades_setup_fk are what JRN-01 and JRN-04 translate into 409 ACCOUNT_IN_USE,
-- INSTRUMENT_IN_USE and SETUP_IN_USE (decision 34). The table holds every column of DATABASE §7 (decision 4): later
-- features only add constraints (JRN-03: trades_import_batch_fk, trades_account_position_uq) and write rule_flags
-- (JRN-13). Results are computed by the application (decision 8) and stored on every change.

CREATE TABLE journal.trades (
    id                   UUID          NOT NULL,
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    created_by           VARCHAR(64)   NOT NULL,
    updated_by           VARCHAR(64)   NOT NULL,
    version              BIGINT        NOT NULL DEFAULT 0,
    user_id              UUID          NOT NULL,
    account_id           UUID          NOT NULL,
    instrument_id        UUID          NOT NULL,
    setup_id             UUID,
    direction            VARCHAR(5)    NOT NULL,
    status               VARCHAR(9)    NOT NULL,
    timeframe            VARCHAR(3),
    planned_entry        NUMERIC(20,8),
    planned_sl           NUMERIC(20,8),
    planned_tp           NUMERIC(20,8),
    planned_size         NUMERIC(14,4),
    opened_at            TIMESTAMPTZ,
    closed_at            TIMESTAMPTZ,
    entry_price          NUMERIC(20,8),
    size                 NUMERIC(14,4),
    initial_sl           NUMERIC(20,8),
    initial_tp           NUMERIC(20,8),
    final_sl             NUMERIC(20,8),
    final_tp             NUMERIC(20,8),
    commission           NUMERIC(19,4) NOT NULL DEFAULT 0,
    swap                 NUMERIC(19,4) NOT NULL DEFAULT 0,
    gross_result         NUMERIC(19,4),
    net_result           NUMERIC(19,4),
    initial_risk         NUMERIC(19,4),
    r_multiple           NUMERIC(10,4),
    rule_flags           JSONB         NOT NULL DEFAULT '[]'::jsonb,
    source               VARCHAR(6)    NOT NULL DEFAULT 'MANUAL',
    import_batch_id      UUID,
    external_position_id VARCHAR(64),
    CONSTRAINT trades_pkey PRIMARY KEY (id),
    CONSTRAINT trades_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT trades_account_fk FOREIGN KEY (account_id, user_id)
        REFERENCES journal.trading_accounts (id, user_id),
    CONSTRAINT trades_instrument_fk FOREIGN KEY (instrument_id, user_id)
        REFERENCES journal.instruments (id, user_id),
    CONSTRAINT trades_setup_fk FOREIGN KEY (setup_id, user_id)
        REFERENCES journal.setups (id, user_id),
    CONSTRAINT trades_direction_chk CHECK (direction IN ('LONG', 'SHORT')),
    CONSTRAINT trades_status_chk CHECK (status IN ('PLANNED', 'OPEN', 'CLOSED', 'CANCELLED')),
    CONSTRAINT trades_timeframe_chk
        CHECK (timeframe IS NULL OR timeframe IN ('M1', 'M5', 'M15', 'M30', 'H1', 'H4', 'D1', 'W1', 'MN1')),
    CONSTRAINT trades_source_chk CHECK (source IN ('MANUAL', 'IMPORT')),
    CONSTRAINT trades_entry_chk CHECK (
        status NOT IN ('OPEN', 'CLOSED') OR (opened_at IS NOT NULL AND entry_price IS NOT NULL AND size IS NOT NULL)),
    CONSTRAINT trades_closed_chk CHECK (
        status <> 'CLOSED' OR (closed_at IS NOT NULL AND gross_result IS NOT NULL AND net_result IS NOT NULL)),
    CONSTRAINT trades_rule_flags_chk CHECK (jsonb_typeof(rule_flags) = 'array')
);

CREATE INDEX trades_user_opened_idx ON journal.trades (user_id, opened_at DESC);
CREATE INDEX trades_user_closed_idx ON journal.trades (user_id, closed_at DESC);
CREATE INDEX trades_setup_idx ON journal.trades (setup_id);
CREATE INDEX trades_instrument_idx ON journal.trades (instrument_id);
-- The foreign key to the account is checked when an account is deleted; this keeps that check an index lookup.
CREATE INDEX trades_account_idx ON journal.trades (account_id);

-- One row per (partial) exit. result is the exit's money result in the account currency: computed from the prices
-- (decision 8) unless result_entered, when the member or an import gave it.
CREATE TABLE journal.trade_exits (
    id             UUID          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    created_by     VARCHAR(64)   NOT NULL,
    updated_by     VARCHAR(64)   NOT NULL,
    user_id        UUID          NOT NULL,
    trade_id       UUID          NOT NULL,
    exited_at      TIMESTAMPTZ   NOT NULL,
    price          NUMERIC(20,8) NOT NULL,
    size           NUMERIC(14,4) NOT NULL,
    result         NUMERIC(19,4) NOT NULL,
    result_entered BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT trade_exits_pkey PRIMARY KEY (id),
    CONSTRAINT trade_exits_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_exits_price_chk CHECK (price > 0),
    CONSTRAINT trade_exits_size_chk CHECK (size > 0)
);

CREATE INDEX trade_exits_trade_idx ON journal.trade_exits (trade_id);

CREATE TABLE journal.trade_tags (
    trade_id   UUID        NOT NULL,
    tag        VARCHAR(30) NOT NULL,
    user_id    UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT trade_tags_pkey PRIMARY KEY (trade_id, tag),
    CONSTRAINT trade_tags_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_tags_tag_chk CHECK (tag ~ '^[a-z0-9-]{1,30}$')
);

CREATE INDEX trade_tags_user_tag_idx ON journal.trade_tags (user_id, tag);

COMMENT ON TABLE journal.trades IS 'JRN-02: a Member''s Trades; results computed by the application and stored';
