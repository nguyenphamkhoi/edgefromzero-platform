-- Forum subscriptions (FRM-10): a Member's Watch level for one Thread or one Category, and the Member's Auto-watch
-- setting. The effective level of a Thread is the Member's Thread row, else their Category row, else NORMAL (no row).
-- target_id names a Thread or a Category of this schema; no foreign key, since a row points at one of two tables.
-- user_id is an identity account (another module, no foreign key); forum.account-deletion deletes both tables' rows.

CREATE TABLE forum.subscriptions (
    user_id     UUID        NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id   UUID        NOT NULL,
    level       VARCHAR(16) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT subscriptions_pk PRIMARY KEY (user_id, target_type, target_id),
    CONSTRAINT subscriptions_target_type_chk CHECK (target_type IN ('THREAD', 'CATEGORY')),
    CONSTRAINT subscriptions_level_chk CHECK (level IN ('WATCHING', 'NORMAL', 'MUTED'))
);

-- The watcher lookup of a new Reply: the rows of one Thread and of its Category.
CREATE INDEX subscriptions_target_idx ON forum.subscriptions (target_type, target_id, level);

-- Absent row = the defaults (Auto-watch on).
CREATE TABLE forum.member_settings (
    user_id    UUID        NOT NULL,
    auto_watch BOOLEAN     NOT NULL DEFAULT true,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT member_settings_pk PRIMARY KEY (user_id)
);
