package com.edgefromzero.journal.share.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A Shared trade (JRN-15): the anonymised copy of one closed Trade its owner posted to the forum. The projection never
 * changes; only the status moves, once, from {@code SHARED} to {@code UNSHARED}. {@code tradeId} is null once the Trade
 * is deleted (the share was unshared first).
 */
public record SharedTrade(
        UUID id,
        UUID userId,
        UUID tradeId,
        Projection projection,
        ShareStatus status,
        Instant sharedAt,
        Instant unsharedAt) {

    /**
     * The stored post: the title, the sanitized body HTML with its image elements, and the storage keys of the public
     * image copies.
     */
    public record Projection(String title, String bodyHtml, List<String> imageKeys) {

        public Projection {
            imageKeys = List.copyOf(imageKeys);
        }
    }

    public static SharedTrade shared(UUID id, UUID userId, UUID tradeId, Projection projection, Instant now) {
        return new SharedTrade(id, userId, tradeId, projection, ShareStatus.SHARED, now, null);
    }

    /** The share taken back now; an unshared one is refused. */
    public SharedTrade unshared(Instant now) {
        if (status != ShareStatus.SHARED) {
            throw new ShareTransitionException("This trade is already unshared.");
        }
        return new SharedTrade(id, userId, tradeId, projection, ShareStatus.UNSHARED, sharedAt, now);
    }
}
