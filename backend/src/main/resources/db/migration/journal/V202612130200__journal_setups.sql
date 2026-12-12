-- JRN-04: a Member's Setups (playbook entries). Every row is the owner's (user_id); trades reference a Setup through
-- the composite foreign key (setup_id, user_id) -> setups (id, user_id) (setups_id_user_uq, Phase 3 plan decision 3).

CREATE TABLE journal.setups (
    id          UUID          NOT NULL,
    created_at  TIMESTAMPTZ   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL,
    created_by  VARCHAR(64)   NOT NULL,
    updated_by  VARCHAR(64)   NOT NULL,
    version     BIGINT        NOT NULL DEFAULT 0,
    user_id     UUID          NOT NULL,
    name        VARCHAR(60)   NOT NULL,
    description VARCHAR(2000),
    timeframes  JSONB         NOT NULL,
    rules       JSONB         NOT NULL DEFAULT '[]'::jsonb,
    confluences JSONB         NOT NULL DEFAULT '[]'::jsonb,
    active      BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT setups_pkey PRIMARY KEY (id),
    CONSTRAINT setups_user_name_uq UNIQUE (user_id, name),
    CONSTRAINT setups_id_user_uq UNIQUE (id, user_id),
    CONSTRAINT setups_timeframes_chk CHECK (jsonb_typeof(timeframes) = 'array' AND jsonb_array_length(timeframes) > 0),
    CONSTRAINT setups_rules_chk CHECK (jsonb_typeof(rules) = 'array' AND jsonb_array_length(rules) <= 20),
    CONSTRAINT setups_confluences_chk
        CHECK (jsonb_typeof(confluences) = 'array' AND jsonb_array_length(confluences) <= 20)
);

COMMENT ON TABLE journal.setups IS 'JRN-04: a Member''s Setups; rules keep the order the owner sent';
