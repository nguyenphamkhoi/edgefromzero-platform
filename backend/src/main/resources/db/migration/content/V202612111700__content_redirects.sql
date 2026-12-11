-- Redirects (CMS-06). One row per old Post path that answers 301: both paths are internal post paths /posts/<slug>/
-- (at most 100 characters), so no Redirect can lead off the site. The code keeps every chain at one hop: a slug change
-- rewrites every Redirect that pointed to the old path, and a new Redirect is stored pointing to the final target. A
-- slug change writes its Redirect in the transaction that changes the Post's slug. hits and last_hit_at are counted
-- only by the public API's 301 (Phase 2 decision 48); the read-only PostDirectory.resolveRedirect counts nothing.

CREATE TABLE content.redirects (
    id          UUID         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    created_by  VARCHAR(64)  NOT NULL,
    updated_by  VARCHAR(64)  NOT NULL,
    from_path   VARCHAR(100) NOT NULL,
    to_path     VARCHAR(100) NOT NULL,
    status_code SMALLINT     NOT NULL DEFAULT 301,
    hits        BIGINT       NOT NULL DEFAULT 0,
    last_hit_at TIMESTAMPTZ,
    CONSTRAINT redirects_pkey PRIMARY KEY (id),
    CONSTRAINT redirects_from_uq UNIQUE (from_path),
    CONSTRAINT redirects_status_chk CHECK (status_code = 301),
    CONSTRAINT redirects_from_path_chk CHECK (from_path ~ '^/posts/[a-z0-9]+(-[a-z0-9]+)*/$'),
    CONSTRAINT redirects_to_path_chk CHECK (to_path ~ '^/posts/[a-z0-9]+(-[a-z0-9]+)*/$'),
    CONSTRAINT redirects_no_loop_chk CHECK (from_path <> to_path),
    CONSTRAINT redirects_hits_chk CHECK (hits >= 0)
);

-- The collapse of a slug change rewrites every Redirect whose target is the old path.
CREATE INDEX redirects_to_path_idx ON content.redirects (to_path);
-- The admin list: newest first.
CREATE INDEX redirects_created_at_idx ON content.redirects (created_at DESC, id DESC);
