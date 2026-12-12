-- Forum Threads (FRM-03): every column DATABASE section 6 lists (Phase 2 decision 3); later features fill pinned, locked,
-- accepted_reply_id (foreign key by FRM-07), reply_count (FRM-04), post_id (CMS-08) and the HIDDEN/PENDING_APPROVAL states.
-- The human-facing number comes from forum.thread_number_seq; the slug follows the title and is not unique (the number is
-- the key). Limits are enforced in code (precise errors) and here (the safety net).

CREATE SEQUENCE forum.thread_number_seq AS BIGINT START WITH 1;

CREATE TABLE forum.threads (
    id                UUID         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    created_by        VARCHAR(64)  NOT NULL,
    updated_by        VARCHAR(64)  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    deleted_at        TIMESTAMPTZ,
    number            BIGINT       NOT NULL,
    slug              VARCHAR(80)  NOT NULL,
    category_id       UUID         NOT NULL,
    author_id         UUID,
    title             VARCHAR(120) NOT NULL,
    first_body_html   TEXT         NOT NULL,
    first_body_text   TEXT         NOT NULL,
    status            VARCHAR(16)  NOT NULL DEFAULT 'VISIBLE',
    pinned            VARCHAR(8)   NOT NULL DEFAULT 'NONE',
    locked            BOOLEAN      NOT NULL DEFAULT FALSE,
    accepted_reply_id UUID,
    reply_count       INT          NOT NULL DEFAULT 0,
    last_reply_at     TIMESTAMPTZ  NOT NULL,
    view_count        BIGINT       NOT NULL DEFAULT 0,
    post_id           UUID,
    edited_at         TIMESTAMPTZ,
    search_vector     TSVECTOR GENERATED ALWAYS AS (
                          setweight(to_tsvector('english', coalesce(title, '')), 'A')
                          || setweight(to_tsvector('english', coalesce(first_body_text, '')), 'B')) STORED,
    CONSTRAINT threads_pkey PRIMARY KEY (id),
    CONSTRAINT threads_number_uq UNIQUE (number),
    CONSTRAINT threads_category_fk FOREIGN KEY (category_id) REFERENCES forum.categories (id),
    CONSTRAINT threads_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) <= 80),
    CONSTRAINT threads_title_chk CHECK (char_length(btrim(title)) BETWEEN 10 AND 120),
    CONSTRAINT threads_status_chk CHECK (status IN ('VISIBLE', 'HIDDEN', 'PENDING_APPROVAL')),
    CONSTRAINT threads_pinned_chk CHECK (pinned IN ('NONE', 'CATEGORY', 'GLOBAL')),
    CONSTRAINT threads_reply_count_chk CHECK (reply_count >= 0),
    CONSTRAINT threads_view_count_chk CHECK (view_count >= 0)
);

CREATE UNIQUE INDEX threads_post_uq ON forum.threads (post_id) WHERE post_id IS NOT NULL;
CREATE INDEX threads_category_activity_idx ON forum.threads (category_id, last_reply_at DESC);
CREATE INDEX threads_author_idx ON forum.threads (author_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX threads_activity_idx ON forum.threads (last_reply_at DESC) WHERE deleted_at IS NULL AND status = 'VISIBLE';
CREATE INDEX threads_search_idx ON forum.threads USING GIN (search_vector);
