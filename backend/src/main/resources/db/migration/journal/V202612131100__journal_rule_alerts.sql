-- JRN-13: Rule alerts. One row per rule a Trade broke when it got its entry (Phase 3 plan decision 26): the rule and
-- its limit at the time. The row reaches the Trade through the composite foreign key (trade_id, user_id) ->
-- trades (id, user_id) (decision 3), so it can never point at another member's Trade, and it goes with the Trade.
-- trades.rule_flags (built by JRN-02) holds the same rules' names on the Trade.

CREATE TABLE journal.rule_alerts (
    id          UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    trade_id    UUID        NOT NULL,
    rule        VARCHAR(16) NOT NULL,
    limit_value INT         NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT rule_alerts_pkey PRIMARY KEY (id),
    CONSTRAINT rule_alerts_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT rule_alerts_rule_chk CHECK (rule IN ('AFTER_LOSS', 'MAX_PER_DAY')),
    CONSTRAINT rule_alerts_limit_chk CHECK (limit_value > 0),
    CONSTRAINT rule_alerts_trade_rule_uq UNIQUE (trade_id, rule)
);

CREATE INDEX rule_alerts_user_created_idx ON journal.rule_alerts (user_id, created_at DESC);

COMMENT ON TABLE journal.rule_alerts IS 'JRN-13: a rule a Trade broke at its entry, with the limit at the time';
