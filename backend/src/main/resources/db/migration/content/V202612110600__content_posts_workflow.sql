-- Publishing workflow (CMS-02). No new column: CMS-01 created them all (Phase 2 decision 3).
-- The job content.publish-scheduled reads due posts through posts_scheduled_idx; a Scheduled Post always has its time.

ALTER TABLE content.posts
    ADD CONSTRAINT posts_scheduled_chk CHECK (status <> 'SCHEDULED' OR scheduled_at IS NOT NULL);

CREATE INDEX posts_scheduled_idx ON content.posts (scheduled_at) WHERE status = 'SCHEDULED';
