-- Revisions (CMS-03). A Revision is a copy of a Post's title, Excerpt and sanitized body as saved, numbered from 1 per
-- Post with no gap. reason holds every value of DATABASE section 5 at once (Phase 2 decision 45): SUBMIT,
-- EDIT_PUBLISHED and RESTORE are written by CMS-03, PREVIEW by CMS-15 (never a "last published" Revision), IMPORT by
-- Phase 4. review_comment is the send-back Review comment, kept on the newest SUBMIT Revision.
-- created_by is the account id of who made the change (the who of the Revision), or 'system'.
-- post_revisions_post_number_uq is the post_id index too: every read names post_id first.

CREATE TABLE content.post_revisions (
    id             UUID          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    created_by     VARCHAR(64)   NOT NULL,
    updated_by     VARCHAR(64)   NOT NULL,
    post_id        UUID          NOT NULL,
    number         INTEGER       NOT NULL,
    title          VARCHAR(70)   NOT NULL,
    excerpt        VARCHAR(160)  NOT NULL,
    body_html      TEXT          NOT NULL,
    reason         VARCHAR(16)   NOT NULL,
    review_comment VARCHAR(1000),
    CONSTRAINT post_revisions_pkey PRIMARY KEY (id),
    CONSTRAINT post_revisions_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE,
    CONSTRAINT post_revisions_post_number_uq UNIQUE (post_id, number),
    CONSTRAINT post_revisions_number_chk CHECK (number >= 1),
    CONSTRAINT post_revisions_reason_chk
        CHECK (reason IN ('SUBMIT', 'EDIT_PUBLISHED', 'RESTORE', 'PREVIEW', 'IMPORT')),
    CONSTRAINT post_revisions_review_comment_chk CHECK (review_comment IS NULL OR btrim(review_comment) <> '')
);
