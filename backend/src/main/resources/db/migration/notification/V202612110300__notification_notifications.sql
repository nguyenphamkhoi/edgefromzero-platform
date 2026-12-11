-- NTF-01: in-app Notifications, the rows behind a Member's bell. user_id is another module's id (no foreign key).
-- One row per Member, source event and type: a second delivery of the same event writes nothing (ON CONFLICT DO NOTHING).
-- The link is a site-relative path (never an absolute URL or //host), so the bell cannot become an open redirect; the
-- code refuses anything else first, this check is the safety net. Rows are deleted after 180 days (job
-- notification.notification-cleanup).

CREATE TABLE notification.notifications (
    id              UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    created_by      VARCHAR(64)  NOT NULL,
    updated_by      VARCHAR(64)  NOT NULL,
    user_id         UUID         NOT NULL,
    type            VARCHAR(32)  NOT NULL,
    title           VARCHAR(200) NOT NULL,
    link            VARCHAR(300) NOT NULL,
    read_at         TIMESTAMPTZ,
    source_event_id UUID         NOT NULL,
    CONSTRAINT notifications_pkey PRIMARY KEY (id),
    CONSTRAINT notifications_source_uq UNIQUE (user_id, source_event_id, type),
    CONSTRAINT notifications_type_chk CHECK (type IN ('REPLY_IN_WATCHED', 'MENTION', 'ANSWER_ACCEPTED', 'REPORT_OUTCOME',
                                                      'MODERATION_QUEUE', 'RULE_ALERT', 'WEEKLY_REVIEW_DUE')),
    CONSTRAINT notifications_title_chk CHECK (char_length(btrim(title)) > 0),
    CONSTRAINT notifications_link_chk CHECK (left(link, 1) = '/' AND left(link, 2) <> '//' AND strpos(link, '\') = 0)
);

CREATE INDEX notifications_user_idx ON notification.notifications (user_id, read_at, created_at DESC);
