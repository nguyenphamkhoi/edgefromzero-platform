-- Forum anti-spam (FRM-14). forum.images: the images a Member uploaded for their Threads and Replies (from trust level 1,
-- ADR 0010 and 0012); the per-member quota sums bytes, the hourly upload limit counts created_at, and a body may hold
-- only the author's own rows (/media/forum/... is public/forum/...). user_id is an identity account (another module, no
-- foreign key). The daily posting limits count the member's own threads and replies of the last 24 hours, deleted ones
-- included (deleting a Reply gives no new budget), so both tables get a full (author_id, created_at) index next to the
-- partial ones. Pending-approval Replies get a partial index for the Moderation queue (Threads already have
-- threads_not_visible_idx).

CREATE TABLE forum.images (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    user_id    UUID         NOT NULL,
    file_key   VARCHAR(200) NOT NULL,
    bytes      BIGINT       NOT NULL,
    width      INT          NOT NULL,
    height     INT          NOT NULL,
    CONSTRAINT images_pkey PRIMARY KEY (id),
    CONSTRAINT images_file_key_uq UNIQUE (file_key),
    CONSTRAINT images_file_key_chk CHECK (file_key ~ '^public/forum/[a-z0-9/-]+\.(png|jpg)$'),
    CONSTRAINT images_size_chk CHECK (bytes > 0 AND width > 0 AND height > 0)
);

CREATE INDEX images_user_idx ON forum.images (user_id, created_at);

CREATE INDEX threads_author_created_idx ON forum.threads (author_id, created_at);
CREATE INDEX replies_author_created_idx ON forum.replies (author_id, created_at);
CREATE INDEX replies_pending_idx ON forum.replies (created_at) WHERE status = 'PENDING_APPROVAL' AND deleted_at IS NULL;
