-- Read tracking (FRM-15). read_states: per Member and Thread the highest Reply number they have read (0 = the first post
-- only); a "seen" ping stores max(stored, sent) by one upsert, so the position never moves back. member_activity: the
-- visit data of Phase 2 decision 21 (days visited, reading minutes, last seen day), fed by the same ping; last_counted_at
-- is the last counted reading minute, so a minute is counted at most once a minute by one conditional UPDATE. user_id is
-- an identity account (no foreign key across schemas); both are deleted with the account (forum.account-deletion).

CREATE TABLE forum.read_states (
    user_id          UUID        NOT NULL,
    thread_id        UUID        NOT NULL,
    last_read_number INT         NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT read_states_pkey PRIMARY KEY (user_id, thread_id),
    CONSTRAINT read_states_thread_fk FOREIGN KEY (thread_id) REFERENCES forum.threads (id) ON DELETE CASCADE,
    CONSTRAINT read_states_number_chk CHECK (last_read_number >= 0)
);

CREATE INDEX read_states_thread_idx ON forum.read_states (thread_id);

CREATE TABLE forum.member_activity (
    user_id         UUID        NOT NULL,
    days_visited    INT         NOT NULL DEFAULT 0,
    read_minutes    INT         NOT NULL DEFAULT 0,
    last_seen_on    DATE        NOT NULL,
    last_counted_at TIMESTAMPTZ,
    CONSTRAINT member_activity_pkey PRIMARY KEY (user_id),
    CONSTRAINT member_activity_days_chk CHECK (days_visited >= 0),
    CONSTRAINT member_activity_minutes_chk CHECK (read_minutes >= 0)
);
