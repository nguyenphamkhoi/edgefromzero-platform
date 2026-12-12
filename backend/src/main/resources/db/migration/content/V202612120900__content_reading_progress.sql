-- Reading progress (CMS-14, Phase 2 decision 27). A row says that a Member read a Post to its end (or marked it read by
-- hand). user_id is the account id of the identity module and has no foreign key (another module's schema). Marking is
-- INSERT ... ON CONFLICT (user_id, post_id) DO NOTHING, so repeated and simultaneous requests leave one row with the
-- earliest read_at. Only a Published Post is marked; rows of a Post unpublished later stay and are hidden from the list
-- until it is published again. Personal data: exported with the account and deleted by content.account-deletion.

CREATE TABLE content.reading_progress (
    user_id UUID        NOT NULL,
    post_id UUID        NOT NULL,
    read_at TIMESTAMPTZ NOT NULL,
    -- Also the index of the Member's own list (every read names user_id first).
    CONSTRAINT reading_progress_pkey PRIMARY KEY (user_id, post_id),
    CONSTRAINT reading_progress_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE
);

-- The foreign key's index.
CREATE INDEX reading_progress_post_idx ON content.reading_progress (post_id);
