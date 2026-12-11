-- Forum moderation (FRM-08): no new column (pinned, locked, status and category_id are FRM-03's). Two partial indexes:
-- the few pinned Threads of a Category for the top of its "latest" list, and the few Threads that are not visible
-- (hidden or pending approval) for the staff's reads.

CREATE INDEX threads_pinned_idx ON forum.threads (category_id, last_reply_at DESC) WHERE pinned <> 'NONE';
CREATE INDEX threads_not_visible_idx ON forum.threads (status) WHERE status <> 'VISIBLE';
