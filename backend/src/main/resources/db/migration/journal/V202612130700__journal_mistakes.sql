-- JRN-09: a Member's Mistakes in four groups and the Mistakes marked on a Trade with their estimated cost in R. Every
-- row is the owner's (user_id). The default list is copied into each member's own rows on first read (Phase 3 plan
-- decision 6) with INSERT … ON CONFLICT DO NOTHING against mistakes_user_seed_uq, so two first reads at once make each
-- default once. A merged Mistake points at its target through (merged_into_id, user_id) (decision 21).

CREATE TABLE journal.mistakes (
    id             UUID         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    created_by     VARCHAR(64)  NOT NULL,
    updated_by     VARCHAR(64)  NOT NULL,
    user_id        UUID         NOT NULL,
    mistake_group  VARCHAR(10)  NOT NULL,
    name           VARCHAR(60)  NOT NULL,
    seed_key       VARCHAR(40),
    retired        BOOLEAN      NOT NULL DEFAULT FALSE,
    merged_into_id UUID,
    CONSTRAINT mistakes_pkey PRIMARY KEY (id),
    CONSTRAINT mistakes_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT mistakes_merged_into_fk FOREIGN KEY (merged_into_id, user_id)
        REFERENCES journal.mistakes (id, user_id),
    CONSTRAINT mistakes_group_chk CHECK (mistake_group IN ('PLAN', 'EXECUTION', 'RISK', 'PSYCHOLOGY')),
    CONSTRAINT mistakes_name_chk CHECK (char_length(btrim(name)) BETWEEN 2 AND 60),
    CONSTRAINT mistakes_merged_chk CHECK (merged_into_id IS NULL OR (retired AND merged_into_id <> id))
);

-- A name is unique per member regardless of case (409 MISTAKE_NAME_TAKEN).
CREATE UNIQUE INDEX mistakes_user_name_uq ON journal.mistakes (user_id, lower(name));
-- Each default is copied once per member.
CREATE UNIQUE INDEX mistakes_user_seed_uq ON journal.mistakes (user_id, seed_key) WHERE seed_key IS NOT NULL;

CREATE TABLE journal.trade_mistakes (
    trade_id   UUID          NOT NULL,
    mistake_id UUID          NOT NULL,
    user_id    UUID          NOT NULL,
    cost_r     NUMERIC(10,4),
    created_at TIMESTAMPTZ   NOT NULL,
    CONSTRAINT trade_mistakes_pkey PRIMARY KEY (trade_id, mistake_id),
    CONSTRAINT trade_mistakes_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_mistakes_mistake_fk FOREIGN KEY (mistake_id, user_id)
        REFERENCES journal.mistakes (id, user_id),
    CONSTRAINT trade_mistakes_cost_chk CHECK (cost_r IS NULL OR (cost_r >= 0 AND cost_r <= 100))
);

-- The trade counts of the list and the merge read a Mistake's rows.
CREATE INDEX trade_mistakes_mistake_idx ON journal.trade_mistakes (mistake_id);

COMMENT ON TABLE journal.mistakes IS 'JRN-09: a Member''s Mistakes; defaults copied per member (seed_key)';
COMMENT ON TABLE journal.trade_mistakes IS 'JRN-09: the Mistakes marked on a Trade with their estimated cost in R';
