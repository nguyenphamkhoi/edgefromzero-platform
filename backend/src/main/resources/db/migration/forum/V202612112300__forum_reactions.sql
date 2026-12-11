-- Forum Reactions (FRM-06): one of five fixed signs a Member puts on someone else's Forum post, at most one of each kind
-- per member and post. A post is a Thread's first post (THREAD, the thread id) or a Reply (REPLY, the reply id); there is
-- no foreign key to the target (one table, two parents), the application checks it. A toggle deletes the row when present
-- and inserts it with ON CONFLICT DO NOTHING when absent, so two simultaneous toggles never fail on the primary key.
-- The primary key's leading columns (target_type, target_id) serve the counts of a page; created_at serves the "top in a
-- period" sort. Rows of a deleted account stay (Phase 2 decision 33).

CREATE TABLE forum.reactions (
    target_type VARCHAR(8)  NOT NULL,
    target_id   UUID        NOT NULL,
    user_id     UUID        NOT NULL,
    kind        VARCHAR(16) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT reactions_pkey PRIMARY KEY (target_type, target_id, user_id, kind),
    CONSTRAINT reactions_target_type_chk CHECK (target_type IN ('THREAD', 'REPLY')),
    CONSTRAINT reactions_kind_chk CHECK (kind IN ('thumbs_up', 'heart', 'target', 'bulb', 'laugh'))
);

CREATE INDEX reactions_created_idx ON forum.reactions (created_at);
