-- Discussion threads (CMS-08): the system Thread of a blog post takes the post's title, which may be shorter than the
-- 10 characters a Member's title needs ("Q3 review"). The check keeps 10–120 for every other Thread and 1–120 for a
-- Thread with post_id set. Only widens what is allowed, so the previous image runs on this schema unchanged.

ALTER TABLE forum.threads DROP CONSTRAINT threads_title_chk;

ALTER TABLE forum.threads
    ADD CONSTRAINT threads_title_chk CHECK (
        char_length(btrim(title)) BETWEEN 10 AND 120
        OR (post_id IS NOT NULL AND char_length(btrim(title)) BETWEEN 1 AND 120));
