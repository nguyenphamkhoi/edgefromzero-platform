-- Posts, Topics and their link (CMS-01). Every column DATABASE section 5 lists for posts is created here (Phase 2
-- decision 3); CMS-02 and later features fill status, published_at, scheduled_at, first_published_at, slug_frozen,
-- updated_content_at and source_hash. author_id is NULL once the Author's account is deleted (decision 33).
-- Limits are enforced in code (precise errors) and here (the safety net).

CREATE TABLE content.posts (
    id                 UUID         NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,
    created_by         VARCHAR(64)  NOT NULL,
    updated_by         VARCHAR(64)  NOT NULL,
    version            BIGINT       NOT NULL DEFAULT 0,
    slug               VARCHAR(80)  NOT NULL,
    title              VARCHAR(70)  NOT NULL,
    excerpt            VARCHAR(160) NOT NULL,
    kind               VARCHAR(16)  NOT NULL,
    error_text         VARCHAR(200),
    body_html          TEXT         NOT NULL,
    body_text          TEXT         NOT NULL,
    status             VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    author_id          UUID,
    published_at       TIMESTAMPTZ,
    scheduled_at       TIMESTAMPTZ,
    updated_content_at TIMESTAMPTZ,
    youtube_id         VARCHAR(11),
    repo_ref           VARCHAR(100),
    cover_key          VARCHAR(255),
    cover_alt          VARCHAR(200),
    first_published_at TIMESTAMPTZ,
    slug_frozen        BOOLEAN      NOT NULL DEFAULT FALSE,
    source_hash        CHAR(64),
    -- ADR 0015: title A, excerpt B, the body's plain text C; never the markup.
    search_vector      TSVECTOR GENERATED ALWAYS AS (
                           setweight(to_tsvector('english', coalesce(title, '')), 'A')
                           || setweight(to_tsvector('english', coalesce(excerpt, '')), 'B')
                           || setweight(to_tsvector('english', coalesce(body_text, '')), 'C')) STORED,
    CONSTRAINT posts_pkey PRIMARY KEY (id),
    CONSTRAINT posts_slug_uq UNIQUE (slug),
    CONSTRAINT posts_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT posts_title_chk CHECK (btrim(title) <> ''),
    CONSTRAINT posts_excerpt_chk CHECK (char_length(excerpt) BETWEEN 50 AND 160),
    CONSTRAINT posts_kind_chk CHECK (kind IN ('article', 'show-notes', 'gotcha')),
    CONSTRAINT posts_status_chk CHECK (status IN ('DRAFT', 'IN_REVIEW', 'SCHEDULED', 'PUBLISHED', 'UNPUBLISHED')),
    CONSTRAINT posts_gotcha_error_chk CHECK (kind <> 'gotcha' OR error_text IS NOT NULL),
    CONSTRAINT posts_error_text_chk CHECK (kind = 'gotcha' OR error_text IS NULL),
    CONSTRAINT posts_cover_alt_chk CHECK (cover_key IS NULL OR cover_alt IS NOT NULL),
    CONSTRAINT posts_youtube_id_chk CHECK (youtube_id ~ '^[A-Za-z0-9_-]{11}$'),
    CONSTRAINT posts_repo_ref_chk CHECK (repo_ref ~ '^[A-Za-z0-9._/-]{1,100}$')
);

CREATE INDEX posts_search_idx ON content.posts USING GIN (search_vector);
CREATE INDEX posts_status_published_idx ON content.posts (status, published_at DESC);
CREATE INDEX posts_author_idx ON content.posts (author_id);

-- A Topic is found or created by name; its slug is the old blog's topicSlug (decision 15).
CREATE TABLE content.topics (
    id         UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by VARCHAR(64) NOT NULL,
    updated_by VARCHAR(64) NOT NULL,
    slug       VARCHAR(50) NOT NULL,
    name       VARCHAR(50) NOT NULL,
    CONSTRAINT topics_pkey PRIMARY KEY (id),
    CONSTRAINT topics_slug_uq UNIQUE (slug),
    CONSTRAINT topics_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT topics_name_chk CHECK (btrim(name) <> '')
);

CREATE TABLE content.post_topics (
    post_id    UUID        NOT NULL,
    topic_id   UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT post_topics_pkey PRIMARY KEY (post_id, topic_id),
    CONSTRAINT post_topics_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE,
    CONSTRAINT post_topics_topic_fk FOREIGN KEY (topic_id) REFERENCES content.topics (id)
);

CREATE INDEX post_topics_topic_idx ON content.post_topics (topic_id);
