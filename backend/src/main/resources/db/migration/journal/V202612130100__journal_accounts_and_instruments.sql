-- Trading accounts and Instruments (JRN-01). Every row belongs to one member (user_id, a plain UUID of an identity
-- account, no foreign key across schemas) and every statement filters on it (ADR 0024). The (id, user_id) unique
-- constraints are the targets of the composite foreign keys of later tables (trades, Phase 3 plan decision 3), so a trade
-- can never point at another member's account or instrument; the foreign keys of trades are named trades_account_fk and
-- trades_instrument_fk, and a delete they refuse is answered 409 ACCOUNT_IN_USE / INSTRUMENT_IN_USE (decision 34).
-- Instruments are copied from the default list into each member's own rows on first use (decision 6): seed_key marks a
-- copied default, null for an Instrument the member added.

CREATE TABLE journal.trading_accounts (
    id                        UUID          NOT NULL,
    created_at                TIMESTAMPTZ   NOT NULL,
    updated_at                TIMESTAMPTZ   NOT NULL,
    created_by                VARCHAR(64)   NOT NULL,
    updated_by                VARCHAR(64)   NOT NULL,
    version                   BIGINT        NOT NULL,
    user_id                   UUID          NOT NULL,
    name                      VARCHAR(50)   NOT NULL,
    broker                    VARCHAR(50),
    platform                  VARCHAR(8)    NOT NULL,
    kind                      VARCHAR(8)    NOT NULL,
    currency                  CHAR(3)       NOT NULL,
    server_utc_offset_minutes INT           NOT NULL,
    starting_balance          NUMERIC(19,4) NOT NULL,
    login_number_hash         CHAR(64),
    archived                  BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT trading_accounts_pkey PRIMARY KEY (id),
    CONSTRAINT trading_accounts_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT trading_accounts_name_chk CHECK (char_length(name) BETWEEN 1 AND 50 AND name = btrim(name)),
    CONSTRAINT trading_accounts_broker_chk CHECK (broker IS NULL OR (char_length(broker) BETWEEN 1 AND 50)),
    CONSTRAINT trading_accounts_platform_chk CHECK (platform IN ('MT5', 'OTHER')),
    CONSTRAINT trading_accounts_kind_chk CHECK (kind IN ('DEMO', 'LIVE')),
    CONSTRAINT trading_accounts_currency_chk CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT trading_accounts_offset_chk CHECK (
        server_utc_offset_minutes BETWEEN -720 AND 840 AND server_utc_offset_minutes % 15 = 0),
    CONSTRAINT trading_accounts_balance_chk CHECK (starting_balance >= 0),
    CONSTRAINT trading_accounts_login_hash_chk CHECK (login_number_hash IS NULL OR login_number_hash ~ '^[0-9a-f]{64}$')
);

-- A name is unique per member regardless of case.
CREATE UNIQUE INDEX trading_accounts_user_name_uq ON journal.trading_accounts (user_id, lower(name));

CREATE TABLE journal.instruments (
    id             UUID          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    created_by     VARCHAR(64)   NOT NULL,
    updated_by     VARCHAR(64)   NOT NULL,
    version        BIGINT        NOT NULL,
    user_id        UUID          NOT NULL,
    symbol         VARCHAR(20)   NOT NULL,
    contract_size  NUMERIC(20,8) NOT NULL,
    tick_size      NUMERIC(20,8) NOT NULL,
    tick_value     NUMERIC(19,4) NOT NULL,
    digits         INT           NOT NULL,
    quote_currency CHAR(3)       NOT NULL,
    seed_key       VARCHAR(20),
    CONSTRAINT instruments_pkey PRIMARY KEY (id),
    CONSTRAINT instruments_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT instruments_symbol_chk CHECK (symbol ~ '^[A-Za-z0-9._-]{1,20}$'),
    CONSTRAINT instruments_contract_size_chk CHECK (contract_size > 0),
    CONSTRAINT instruments_tick_size_chk CHECK (tick_size > 0),
    CONSTRAINT instruments_tick_value_chk CHECK (tick_value > 0),
    CONSTRAINT instruments_digits_chk CHECK (digits BETWEEN 0 AND 8),
    CONSTRAINT instruments_quote_currency_chk CHECK (quote_currency ~ '^[A-Z]{3}$')
);

-- A symbol is unique per member regardless of case; the default list is copied with INSERT … ON CONFLICT DO NOTHING
-- against this index, so two first reads at once make the seven rows once.
CREATE UNIQUE INDEX instruments_user_symbol_uq ON journal.instruments (user_id, lower(symbol));
