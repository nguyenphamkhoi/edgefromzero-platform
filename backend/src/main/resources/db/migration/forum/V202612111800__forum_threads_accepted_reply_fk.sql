-- Accepted answer (FRM-07): forum.threads.accepted_reply_id (created by FRM-03) now points at a row of forum.replies. A
-- soft deletion or a hide clears it in code in the same transaction (FRM-04, FRM-08); ON DELETE SET NULL covers a row
-- that is ever removed for good. The partial index serves the foreign key's check and "solved" lookups.

ALTER TABLE forum.threads
    ADD CONSTRAINT threads_accepted_reply_fk FOREIGN KEY (accepted_reply_id) REFERENCES forum.replies (id)
        ON DELETE SET NULL;

CREATE INDEX threads_accepted_reply_idx ON forum.threads (accepted_reply_id) WHERE accepted_reply_id IS NOT NULL;
