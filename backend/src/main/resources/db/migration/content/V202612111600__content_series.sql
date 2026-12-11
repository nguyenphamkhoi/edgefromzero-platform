-- Series and Lessons (CMS-04). A Series orders Posts as its Lessons; a Post is a Lesson of at most one Series
-- (series_lessons_post_uq, checked at once, so the loser of two concurrent places gets its unique violation). Positions
-- run 1..k without gaps; (series_id, position) is unique but deferred to the commit, so a reorder or a move rewrites
-- the positions in one transaction. Every change of a Series' Lessons locks its series row first (FOR UPDATE).
-- The slug never changes after creation, so no Series redirect exists. Limits are enforced in code (precise errors)
-- and here (the safety net).

CREATE TABLE content.series (
    id          UUID         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    created_by  VARCHAR(64)  NOT NULL,
    updated_by  VARCHAR(64)  NOT NULL,
    version     BIGINT       NOT NULL DEFAULT 0,
    slug        VARCHAR(80)  NOT NULL,
    title       VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL,
    status      VARCHAR(16)  NOT NULL,
    CONSTRAINT series_pkey PRIMARY KEY (id),
    CONSTRAINT series_slug_uq UNIQUE (slug),
    CONSTRAINT series_slug_chk CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT series_title_chk CHECK (btrim(title) <> ''),
    CONSTRAINT series_status_chk CHECK (status IN ('ongoing', 'completed'))
);

CREATE TABLE content.series_lessons (
    series_id  UUID        NOT NULL,
    post_id    UUID        NOT NULL,
    position   INTEGER     NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT series_lessons_pkey PRIMARY KEY (series_id, post_id),
    CONSTRAINT series_lessons_series_fk FOREIGN KEY (series_id) REFERENCES content.series (id),
    CONSTRAINT series_lessons_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id),
    CONSTRAINT series_lessons_position_chk CHECK (position >= 1),
    CONSTRAINT series_lessons_position_uq UNIQUE (series_id, position) DEFERRABLE INITIALLY DEFERRED,
    -- Also the index on post_id (the Post page's lookup and the foreign key).
    CONSTRAINT series_lessons_post_uq UNIQUE (post_id)
);
