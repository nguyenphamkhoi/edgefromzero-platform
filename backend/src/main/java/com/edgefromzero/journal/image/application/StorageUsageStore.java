package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.storage.StorageQuota;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code journal.storage_usage}: the bytes of a member's journal image files (Phase 3 plan decision 19). As the journal's
 * {@link StorageQuota} it answers what a member already uses.
 */
public interface StorageUsageStore extends StorageQuota {

    /**
     * Adds {@code bytes} with one conditional {@code UPDATE … WHERE bytes + :n <= :limit} (the row is created on first
     * use); false, and nothing changed, when the total would pass {@code limit}. The row stays locked until the
     * transaction ends, so a parallel addition waits and then sees the new total.
     */
    boolean add(UUID userId, long bytes, long limit, Instant at);

    /** Subtracts {@code bytes} (never below 0). */
    void subtract(UUID userId, long bytes, Instant at);

    /** The member's row is removed (account deletion). */
    void deleteOf(UUID userId);
}
