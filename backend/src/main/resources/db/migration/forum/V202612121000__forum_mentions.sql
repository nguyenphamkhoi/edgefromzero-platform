-- Mentions (FRM-05): the Members a forum post names with @handle and links to. A Thread's first post is
-- target_type THREAD with the Thread's id, a Reply is REPLY with the Reply's id; target_id names a row of one of two
-- tables, so it has no foreign key. mentioned_user_id is an identity account (another module, no foreign key);
-- forum.account-deletion deletes that account's rows. At most 10 per post and never the post's author (code).

CREATE TABLE forum.mentions (
    target_type       VARCHAR(16) NOT NULL,
    target_id         UUID        NOT NULL,
    mentioned_user_id UUID        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT mentions_pk PRIMARY KEY (target_type, target_id, mentioned_user_id),
    CONSTRAINT mentions_target_type_chk CHECK (target_type IN ('THREAD', 'REPLY'))
);

-- A Member's Mentions: account deletion, and later the Member's activity.
CREATE INDEX mentions_mentioned_user_idx ON forum.mentions (mentioned_user_id);
