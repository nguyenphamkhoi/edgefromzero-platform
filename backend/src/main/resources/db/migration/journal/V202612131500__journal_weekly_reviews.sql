-- JRN-11: Weekly reviews. One per member and ISO week (yyyy-Www), the week running from Monday 00:00 to the next
-- Monday 00:00 in the member's time zone (week_start, week_end as instants). figures (JRN-10's summary of the week's
-- closed trades), top_mistakes (up to three) and the best and worst trade are a snapshot taken at creation and
-- refreshed by "Recompute" until the review is completed. best_trade_id and worst_trade_id are plain UUIDs without a
-- foreign key: a deleted Trade shows as gone. notes and focus_next_week are plain text, at most 4 000 characters each
-- (trimmed by the application, null when blank). weekly_reviews_user_week_uq makes the hourly job journal.weekly-review
-- idempotent (a second run or a second instance creates nothing more). Every statement filters on user_id (ADR 0024).

CREATE TABLE journal.weekly_reviews (
    id              UUID          NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    created_by      VARCHAR(64)   NOT NULL,
    updated_by      VARCHAR(64)   NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    user_id         UUID          NOT NULL,
    iso_week        CHAR(8)       NOT NULL,
    week_start      TIMESTAMPTZ   NOT NULL,
    week_end        TIMESTAMPTZ   NOT NULL,
    figures         JSONB         NOT NULL,
    top_mistakes    JSONB         NOT NULL DEFAULT '[]'::jsonb,
    best_trade_id   UUID,
    worst_trade_id  UUID,
    notes           VARCHAR(4000),
    focus_next_week VARCHAR(4000),
    completed_at    TIMESTAMPTZ,
    CONSTRAINT weekly_reviews_pkey PRIMARY KEY (id),
    CONSTRAINT weekly_reviews_user_week_uq UNIQUE (user_id, iso_week),
    CONSTRAINT weekly_reviews_iso_week_chk CHECK (iso_week ~ '^[0-9]{4}-W(0[1-9]|[1-4][0-9]|5[0-3])$'),
    CONSTRAINT weekly_reviews_week_chk CHECK (week_end > week_start),
    CONSTRAINT weekly_reviews_figures_chk CHECK (jsonb_typeof(figures) = 'object'),
    CONSTRAINT weekly_reviews_top_mistakes_chk
        CHECK (jsonb_typeof(top_mistakes) = 'array' AND jsonb_array_length(top_mistakes) <= 3)
);

COMMENT ON TABLE journal.weekly_reviews IS 'JRN-11: a member''s Weekly review of one ISO week; the figures are a snapshot';
