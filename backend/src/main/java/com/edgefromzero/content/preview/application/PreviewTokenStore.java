package com.edgefromzero.content.preview.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.preview_tokens} (CMS-15). */
public interface PreviewTokenStore {

    /** What a valid token points to: one Revision of one Post, and when the link stops working. */
    record Pin(UUID postId, int revisionNumber, Instant expiresAt) {}

    /**
     * Locks the Post's row ({@code FOR UPDATE}) for the rest of the transaction, so a Revision written for the link is
     * numbered under the same lock as the workflow's changes; false when the Post does not exist.
     */
    boolean lockPost(UUID postId);

    /** Deletes every earlier token of the Post, expired ones included, and stores the new one. */
    void replace(UUID postId, String tokenHash, int revisionNumber, Instant expiresAt, Instant createdAt);

    /** The token's Pin when it is stored and {@code expires_at} is after {@code now}. */
    Optional<Pin> findValid(String tokenHash, Instant now);
}
