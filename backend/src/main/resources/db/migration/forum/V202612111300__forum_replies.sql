-- Forum Replies (FRM-04): a message in a Thread after its first post, answering the Thread or another Reply. The number
-- runs per Thread from 1 and is taken while the Thread row is locked (the unique constraint is the backstop, and its
-- index serves the reply list by number). A deletion is soft: the row keeps its number, so quotes and reply_to_id still
-- resolve, and its body is cleared. HIDDEN (FRM-08) and PENDING_APPROVAL (FRM-14) come later.

CREATE TABLE forum.replies (
    id          UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    created_by  VARCHAR(64) NOT NULL,
    updated_by  VARCHAR(64) NOT NULL,
    version     BIGINT      NOT NULL DEFAULT 0,
    deleted_at  TIMESTAMPTZ,
    thread_id   UUID        NOT NULL,
    number      INT         NOT NULL,
    author_id   UUID        NOT NULL,
    reply_to_id UUID,
    body_html   TEXT        NOT NULL,
    body_text   TEXT        NOT NULL,
    status      VARCHAR(16) NOT NULL DEFAULT 'VISIBLE',
    edited_at   TIMESTAMPTZ,
    CONSTRAINT replies_pkey PRIMARY KEY (id),
    CONSTRAINT replies_thread_number_uq UNIQUE (thread_id, number),
    CONSTRAINT replies_thread_fk FOREIGN KEY (thread_id) REFERENCES forum.threads (id),
    CONSTRAINT replies_reply_to_fk FOREIGN KEY (reply_to_id) REFERENCES forum.replies (id),
    CONSTRAINT replies_number_chk CHECK (number >= 1),
    CONSTRAINT replies_status_chk CHECK (status IN ('VISIBLE', 'HIDDEN', 'PENDING_APPROVAL')),
    CONSTRAINT replies_body_chk CHECK (deleted_at IS NOT NULL OR btrim(body_text) <> '')
);

CREATE INDEX replies_reply_to_idx ON forum.replies (reply_to_id);
CREATE INDEX replies_author_idx ON forum.replies (author_id, created_at DESC) WHERE deleted_at IS NULL;
