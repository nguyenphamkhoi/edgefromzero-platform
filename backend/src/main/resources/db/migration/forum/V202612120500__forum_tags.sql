-- Forum Tags (FRM-02): the list Moderators keep, and the Tags of each Thread (at most 3, checked in code).
-- The slug is made from the name at creation and never changes; tags_slug_uq answers a clash, also under concurrency.
-- Deleting a Tag or a Thread deletes its thread_tags rows (ON DELETE CASCADE).

CREATE TABLE forum.tags (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    slug       VARCHAR(30)  NOT NULL,
    name       VARCHAR(30)  NOT NULL,
    CONSTRAINT tags_pkey PRIMARY KEY (id),
    CONSTRAINT tags_slug_uq UNIQUE (slug),
    CONSTRAINT tags_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) <= 30),
    CONSTRAINT tags_name_chk CHECK (char_length(btrim(name)) BETWEEN 2 AND 30)
);

CREATE TABLE forum.thread_tags (
    thread_id  UUID        NOT NULL,
    tag_id     UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT thread_tags_pkey PRIMARY KEY (thread_id, tag_id),
    CONSTRAINT thread_tags_thread_fk FOREIGN KEY (thread_id) REFERENCES forum.threads (id) ON DELETE CASCADE,
    CONSTRAINT thread_tags_tag_fk FOREIGN KEY (tag_id) REFERENCES forum.tags (id) ON DELETE CASCADE
);

CREATE INDEX thread_tags_tag_idx ON forum.thread_tags (tag_id);
