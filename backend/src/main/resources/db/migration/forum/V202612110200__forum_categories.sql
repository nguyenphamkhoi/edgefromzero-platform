-- Forum Categories (FRM-01) and the seeded system Category "Blog discussions" (CMS-08 creates its Threads).
-- Limits are enforced in code (precise errors) and here (the safety net). A system Category cannot be deleted (code);
-- system_key is unique where set.

CREATE TABLE forum.categories (
    id            UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    created_by    VARCHAR(64)  NOT NULL,
    updated_by    VARCHAR(64)  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    slug          VARCHAR(40)  NOT NULL,
    name          VARCHAR(50)  NOT NULL,
    description   VARCHAR(300),
    position      INT          NOT NULL DEFAULT 0,
    colour        CHAR(7)      NOT NULL,
    who_can_start VARCHAR(16)  NOT NULL DEFAULT 'EVERYONE',
    qa_mode       BOOLEAN      NOT NULL DEFAULT FALSE,
    system_key    VARCHAR(32),
    CONSTRAINT categories_pkey PRIMARY KEY (id),
    CONSTRAINT categories_slug_uq UNIQUE (slug),
    CONSTRAINT categories_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug) BETWEEN 2 AND 40),
    CONSTRAINT categories_name_chk CHECK (char_length(btrim(name)) BETWEEN 2 AND 50),
    CONSTRAINT categories_position_chk CHECK (position BETWEEN 0 AND 9999),
    CONSTRAINT categories_colour_chk CHECK (colour ~ '^#[0-9a-f]{6}$'),
    CONSTRAINT categories_who_can_start_chk CHECK (who_can_start IN ('EVERYONE', 'STAFF')),
    CONSTRAINT categories_system_key_chk CHECK (system_key IN ('BLOG_DISCUSSIONS', 'TRADE_REVIEWS'))
);

CREATE UNIQUE INDEX categories_system_key_uq ON forum.categories (system_key) WHERE system_key IS NOT NULL;
CREATE INDEX categories_position_idx ON forum.categories (position, name);

-- The fixed id lets every environment name the same row; only its name, description, colour and position are editable.
INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name, description,
                              position, colour, who_can_start, qa_mode, system_key)
VALUES ('0193b5a0-0000-7000-8000-000000000001', now(), now(), 'system', 'system', 0, 'blog-discussions',
        'Blog discussions', 'One thread for each blog post: questions and comments about the post.', 0, '#2563eb',
        'STAFF', FALSE, 'BLOG_DISCUSSIONS');
