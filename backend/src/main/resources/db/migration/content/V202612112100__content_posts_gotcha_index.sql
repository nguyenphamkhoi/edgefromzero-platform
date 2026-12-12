-- Topics and kinds (CMS-05). The Topic page reads its Posts through post_topics_topic_idx (topic_id), which CMS-01
-- built, so no second index on post_topics is added. The Gotchas list reads Published Gotchas newest first.

CREATE INDEX IF NOT EXISTS posts_gotcha_idx ON content.posts (published_at DESC)
    WHERE kind = 'gotcha' AND status = 'PUBLISHED';
