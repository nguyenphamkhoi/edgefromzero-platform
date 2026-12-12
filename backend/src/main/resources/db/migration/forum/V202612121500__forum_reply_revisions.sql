-- Edit history (FRM-09). A revision keeps the version of a post that an edit replaced, when the edit came more than five
-- minutes after the post was created: the title and first post of a Thread (reply_id NULL) or the body of a Reply. The
-- revision number runs from 1 per post with no gap; it is taken as the highest number plus one in the insert, which runs
-- after the post's own conditional update and so under its row lock (the partial unique indexes are the backstop).
-- edited_by is the account that made the edit (a Moderator for a moderator edit), an identity id without a foreign key;
-- created_at is the time of the edit. Revisions stay when that account is deleted; deleting a Reply deletes its
-- revisions in the same transaction.

CREATE TABLE forum.reply_revisions (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    thread_id  UUID         NOT NULL,
    reply_id   UUID,
    revision   INT          NOT NULL,
    title      VARCHAR(120),
    body_html  TEXT         NOT NULL,
    edited_by  UUID         NOT NULL,
    CONSTRAINT reply_revisions_pkey PRIMARY KEY (id),
    CONSTRAINT reply_revisions_thread_fk FOREIGN KEY (thread_id) REFERENCES forum.threads (id),
    CONSTRAINT reply_revisions_reply_fk FOREIGN KEY (reply_id) REFERENCES forum.replies (id),
    CONSTRAINT reply_revisions_revision_chk CHECK (revision >= 1),
    CONSTRAINT reply_revisions_title_chk CHECK ((reply_id IS NULL) = (title IS NOT NULL))
);

CREATE UNIQUE INDEX reply_revisions_first_uq ON forum.reply_revisions (thread_id, revision) WHERE reply_id IS NULL;
CREATE UNIQUE INDEX reply_revisions_reply_uq ON forum.reply_revisions (reply_id, revision) WHERE reply_id IS NOT NULL;
CREATE INDEX reply_revisions_thread_idx ON forum.reply_revisions (thread_id);
