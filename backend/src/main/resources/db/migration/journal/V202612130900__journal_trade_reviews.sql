-- JRN-08: the Review of a closed Trade, written after it closes: whether the plan was followed, the emotions after it,
-- what went well, the lesson and an optional lesson Post. The Review's Mistakes are trade_mistakes rows (JRN-09). Every
-- row is the owner's (user_id) and every statement filters on it (ADR 0024); the composite foreign key (trade_id,
-- user_id) -> trades (id, user_id) (Phase 3 plan decision 3) keeps it on the owner's Trade and deletes it with the Trade.
-- lesson_post_id is a content Post's id without a foreign key (no cross-schema reference, B1); whether that Post is
-- still published is read through content.facade.PostDirectory. Texts are plain text, at most 2 000 characters (the
-- application trims them and stores a blank one as null). A closed Trade without a row here is "to review" (decision 22).

CREATE TABLE journal.trade_reviews (
    trade_id                UUID          NOT NULL,
    user_id                 UUID          NOT NULL,
    plan_followed           VARCHAR(6)    NOT NULL,
    emotions_after          JSONB         NOT NULL DEFAULT '[]'::jsonb,
    emotion_after_intensity SMALLINT,
    went_well               VARCHAR(2000),
    lesson                  VARCHAR(2000),
    lesson_post_id          UUID,
    reviewed_at             TIMESTAMPTZ   NOT NULL,
    created_at              TIMESTAMPTZ   NOT NULL,
    updated_at              TIMESTAMPTZ   NOT NULL,
    CONSTRAINT trade_reviews_pkey PRIMARY KEY (trade_id),
    CONSTRAINT trade_reviews_trade_fk FOREIGN KEY (trade_id, user_id)
        REFERENCES journal.trades (id, user_id) ON DELETE CASCADE,
    CONSTRAINT trade_reviews_plan_followed_chk CHECK (plan_followed IN ('YES', 'PARTLY', 'NO')),
    CONSTRAINT trade_reviews_intensity_chk
        CHECK (emotion_after_intensity IS NULL OR emotion_after_intensity BETWEEN 1 AND 5),
    CONSTRAINT trade_reviews_emotions_chk CHECK (
        jsonb_typeof(emotions_after) = 'array'
        AND (jsonb_array_length(emotions_after) = 0) = (emotion_after_intensity IS NULL))
);

CREATE INDEX trade_reviews_user_idx ON journal.trade_reviews (user_id);

COMMENT ON TABLE journal.trade_reviews IS 'JRN-08: the Review of a closed Trade; none = "to review"';
