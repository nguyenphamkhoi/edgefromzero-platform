-- Post images (CMS-07). One row per uploaded, re-encoded image under public/content/<yyyy>/<uuid>.<ext> (ADR 0010),
-- written in the upload's request. post_id is NULL until a saved Post's body or Cover refers to the image; the weekly
-- job content.image-sweep deletes rows older than 7 days that no Post, Cover, Revision or Site page refers to (Phase 2
-- decision 47). created_by is the uploader's account id: the per-uploader quota sums bytes over it. alt is the text
-- given at upload; the <img alt> in the body is what the alt check reads.

CREATE TABLE content.post_images (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    post_id    UUID,
    file_key   VARCHAR(255) NOT NULL,
    alt        VARCHAR(200),
    width      INTEGER      NOT NULL,
    height     INTEGER      NOT NULL,
    bytes      BIGINT       NOT NULL,
    CONSTRAINT post_images_pkey PRIMARY KEY (id),
    CONSTRAINT post_images_file_key_uq UNIQUE (file_key),
    CONSTRAINT post_images_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE SET NULL,
    CONSTRAINT post_images_file_key_chk CHECK (file_key ~ '^public/content/[a-z0-9-]+(/[a-z0-9-]+)*\.(png|jpg)$'),
    CONSTRAINT post_images_alt_chk CHECK (alt IS NULL OR btrim(alt) <> ''),
    CONSTRAINT post_images_size_chk CHECK (width > 0 AND height > 0 AND bytes > 0)
);

CREATE INDEX post_images_post_idx ON content.post_images (post_id);
CREATE INDEX post_images_created_by_idx ON content.post_images (created_by, created_at DESC);
CREATE INDEX post_images_created_at_idx ON content.post_images (created_at);
