-- Preview links (CMS-15, Phase 2 decision 26). A Preview link shows one Revision of a Post to anyone holding its token
-- for 7 days, reusable until then. Only the SHA-256 of the token (64 lower-case hex characters) is stored; the raw token
-- is shown once to the issuer and travels in the link's fragment (ADR 0026). Issuing a new link for a Post deletes every
-- earlier row of that Post (expired ones included) in the same transaction, so at most one link per Post works. The
-- pinned Revision is referenced by (post_id, revision_number): later edits of the Post never change what the link shows.
-- No personal data: the issuer is recorded only in the audit entry post.preview-shared.

CREATE TABLE content.preview_tokens (
    token_hash      CHAR(64)    NOT NULL,
    post_id         UUID        NOT NULL,
    revision_number INTEGER     NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT preview_tokens_pkey PRIMARY KEY (token_hash),
    CONSTRAINT preview_tokens_hash_chk CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT preview_tokens_expiry_chk CHECK (expires_at > created_at),
    CONSTRAINT preview_tokens_post_fk FOREIGN KEY (post_id) REFERENCES content.posts (id) ON DELETE CASCADE,
    CONSTRAINT preview_tokens_revision_fk FOREIGN KEY (post_id, revision_number)
        REFERENCES content.post_revisions (post_id, number) ON DELETE CASCADE
);

-- A new link deletes the Post's earlier rows.
CREATE INDEX preview_tokens_post_idx ON content.preview_tokens (post_id);
