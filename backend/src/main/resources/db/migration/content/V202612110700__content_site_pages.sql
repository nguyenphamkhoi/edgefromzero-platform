-- Site pages (CMS-18): About, Privacy policy and Terms, edited by an Administrator and read by every visitor. The three
-- rows are seeded by V202612110701 (Java); no endpoint creates, renames or deletes one, and the slug check holds the set.
-- body_html is the sanitizer's output (POST policy; the request's 300 000 characters are checked in code).

CREATE TABLE content.site_pages (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    version    BIGINT       NOT NULL DEFAULT 0,
    slug       VARCHAR(16)  NOT NULL,
    title      VARCHAR(100) NOT NULL,
    body_html  TEXT         NOT NULL,
    CONSTRAINT site_pages_pkey PRIMARY KEY (id),
    CONSTRAINT site_pages_slug_uq UNIQUE (slug),
    CONSTRAINT site_pages_slug_chk CHECK (slug IN ('about', 'privacy', 'terms')),
    CONSTRAINT site_pages_title_chk CHECK (btrim(title) <> '')
);
