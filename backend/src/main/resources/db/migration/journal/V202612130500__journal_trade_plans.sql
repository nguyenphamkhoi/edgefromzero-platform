-- JRN-05: the Plan of a Trade (the structured reason for taking it), its Pre-trade checklist answers and the member's
-- journal settings. Every row is the owner's (user_id) and every statement filters on it (ADR 0024). A plan and its
-- answers reference the Trade through the composite foreign key (trade_id, user_id) -> trades (id, user_id) (Phase 3
-- plan decision 3), so they can never point at another member's Trade, and they go with the Trade when it is deleted.
-- The plan's Setup is the Trade's setup_id (no column here); planned prices and size live on trades (decision 7). All
-- texts are plain text, at most 2 000 characters (the application trims them and stores a blank one as null).

CREATE TABLE journal.trade_plans (
    trade_id                 UUID          NOT NULL,
    user_id                  UUID          NOT NULL,
    thesis                   VARCHAR(2000),
    confluences              JSONB         NOT NULL DEFAULT '[]'::jsonb,
    htf_context              VARCHAR(2000),
    rationale                VARCHAR(2000),
    invalidation             VARCHAR(2000),
    confidence               SMALLINT,
    emotions_before          JSONB         NOT NULL DEFAULT '[]'::jsonb,
    emotion_before_intensity SMALLINT,
    created_at               TIMESTAMPTZ   NOT NULL,
    updated_at               TIMESTAMPTZ   NOT NULL,
    CONSTRAINT trade_plans_pkey PRIMARY KEY (trade_id),
    CONSTRAINT trade_plans_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_plans_confidence_chk CHECK (confidence IS NULL OR confidence BETWEEN 1 AND 5),
    CONSTRAINT trade_plans_intensity_chk
        CHECK (emotion_before_intensity IS NULL OR emotion_before_intensity BETWEEN 1 AND 5),
    CONSTRAINT trade_plans_confluences_chk
        CHECK (jsonb_typeof(confluences) = 'array' AND jsonb_array_length(confluences) <= 20),
    CONSTRAINT trade_plans_emotions_chk CHECK (
        jsonb_typeof(emotions_before) = 'array'
        AND (jsonb_array_length(emotions_before) = 0) = (emotion_before_intensity IS NULL))
);

CREATE INDEX trade_plans_user_idx ON journal.trade_plans (user_id);

-- One answer per Pre-trade checklist item (the items are built by JRN-12), with the item's text at the time it was
-- answered, so a later change of the Setup or a Mistake merge does not change it; position keeps the order sent.
CREATE TABLE journal.trade_checklist_answers (
    trade_id   UUID         NOT NULL,
    item_key   VARCHAR(80)  NOT NULL,
    user_id    UUID         NOT NULL,
    position   SMALLINT     NOT NULL,
    item_text  VARCHAR(200) NOT NULL,
    answer     VARCHAR(3)   NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT trade_checklist_answers_pkey PRIMARY KEY (trade_id, item_key),
    CONSTRAINT trade_checklist_answers_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_checklist_answers_answer_chk CHECK (answer IN ('YES', 'NO', 'NA'))
);

CREATE INDEX trade_checklist_answers_user_idx ON journal.trade_checklist_answers (user_id);

-- The member's journal settings (decision 16); no row = the defaults (false, 30, 3). A value of 0 turns a rule alert
-- off (JRN-13).
CREATE TABLE journal.rule_settings (
    user_id            UUID        NOT NULL,
    require_plan       BOOLEAN     NOT NULL,
    minutes_after_loss INT         NOT NULL,
    max_trades_per_day INT         NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    CONSTRAINT rule_settings_pkey PRIMARY KEY (user_id),
    CONSTRAINT rule_settings_minutes_chk CHECK (minutes_after_loss BETWEEN 0 AND 1440),
    CONSTRAINT rule_settings_trades_chk CHECK (max_trades_per_day BETWEEN 0 AND 100)
);

COMMENT ON TABLE journal.trade_plans IS 'JRN-05: the Plan (reason) of a Trade; its Setup is trades.setup_id';
COMMENT ON TABLE journal.trade_checklist_answers IS 'JRN-05: Pre-trade checklist answers stored with the Plan';
COMMENT ON TABLE journal.rule_settings IS 'JRN-05: a Member''s journal settings; no row = the defaults';
