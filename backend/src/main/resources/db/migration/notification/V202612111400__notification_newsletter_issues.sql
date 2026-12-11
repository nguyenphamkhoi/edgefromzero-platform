-- NTF-07: newsletter issues and the record of which subscriber was queued for which issue. post_id names a content Post
-- (another module, no foreign key). A send row is written in the same transaction as its email delivery, so the
-- primary key (issue_id, subscriber_id) makes a rerun of the sender job queue each subscriber once.

CREATE TABLE notification.newsletter_issues (
    id              UUID         NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    body_html       TEXT         NOT NULL,
    post_id         UUID,
    status          VARCHAR(8)   NOT NULL,
    recipient_count INTEGER      NOT NULL DEFAULT 0,
    sent_count      INTEGER      NOT NULL DEFAULT 0,
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ,
    version         BIGINT       NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    created_by      VARCHAR(64)  NOT NULL,
    updated_by      VARCHAR(64)  NOT NULL,
    CONSTRAINT newsletter_issues_pkey PRIMARY KEY (id),
    CONSTRAINT newsletter_issues_status_chk CHECK (status IN ('DRAFT', 'SENDING', 'SENT'))
);

CREATE INDEX newsletter_issues_status_idx ON notification.newsletter_issues (status, created_at DESC);

-- At most one issue is sending at a time.
CREATE UNIQUE INDEX newsletter_issues_one_sending_uq ON notification.newsletter_issues (status)
    WHERE status = 'SENDING';

CREATE TABLE notification.newsletter_sends (
    issue_id      UUID        NOT NULL,
    subscriber_id UUID        NOT NULL,
    delivery_id   UUID        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT newsletter_sends_pkey PRIMARY KEY (issue_id, subscriber_id),
    CONSTRAINT newsletter_sends_issue_fk FOREIGN KEY (issue_id) REFERENCES notification.newsletter_issues (id),
    CONSTRAINT newsletter_sends_subscriber_fk FOREIGN KEY (subscriber_id)
        REFERENCES notification.newsletter_subscribers (id) ON DELETE CASCADE,
    CONSTRAINT newsletter_sends_delivery_fk FOREIGN KEY (delivery_id)
        REFERENCES notification.email_deliveries (id) ON DELETE CASCADE
);

CREATE INDEX newsletter_sends_delivery_idx ON notification.newsletter_sends (delivery_id);
