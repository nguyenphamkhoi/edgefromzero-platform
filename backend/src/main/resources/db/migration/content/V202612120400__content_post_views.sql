-- View counts (CMS-13, Phase 2 decision 25). A ping from the Post page writes one post_views_raw row per visitor, Post
-- and UTC day; the visitor hash is SHA-256 of the day's random salt (view_salts), the day, the client IP and the user
-- agent, so neither the IP nor the user agent is ever stored. The primary key makes a repeat of the same visitor on the
-- same day a no-op (INSERT ... ON CONFLICT DO NOTHING). The hourly job content.view-rollup moves raw rows of earlier
-- days into post_views_daily in one statement per batch and then deletes the salts of earlier days, after which a past
-- hash cannot be recomputed. A Post's views = its daily totals + its raw rows.

CREATE TABLE content.post_views_raw (
    post_id      UUID     NOT NULL,
    day          DATE     NOT NULL,
    visitor_hash CHAR(64) NOT NULL,
    CONSTRAINT post_views_raw_pkey PRIMARY KEY (post_id, day, visitor_hash),
    CONSTRAINT post_views_raw_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE,
    CONSTRAINT post_views_raw_hash_chk CHECK (visitor_hash ~ '^[0-9a-f]{64}$')
);

-- The roll-up picks rows of days before today.
CREATE INDEX post_views_raw_day_idx ON content.post_views_raw (day);

CREATE TABLE content.post_views_daily (
    post_id UUID   NOT NULL,
    day     DATE   NOT NULL,
    views   BIGINT NOT NULL,
    CONSTRAINT post_views_daily_pkey PRIMARY KEY (post_id, day),
    CONSTRAINT post_views_daily_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE,
    CONSTRAINT post_views_daily_views_chk CHECK (views > 0)
);

-- PostStats.views(from, to) sums a range of days over every Post.
CREATE INDEX post_views_daily_day_idx ON content.post_views_daily (day);

CREATE TABLE content.view_salts (
    day  DATE  NOT NULL,
    salt BYTEA NOT NULL,
    CONSTRAINT view_salts_pkey PRIMARY KEY (day),
    CONSTRAINT view_salts_salt_chk CHECK (octet_length(salt) = 32)
);
