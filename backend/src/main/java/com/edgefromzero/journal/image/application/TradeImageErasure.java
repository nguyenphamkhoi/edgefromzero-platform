package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.storage.FileStorage;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Trade images and storage usage (subscriber {@code journal.account-deletion}, decision 32)
 * in the subscriber's transaction; the files are deleted after its commit, never on a rollback.
 */
@Component
public class TradeImageErasure {

    private final TradeImageStore images;
    private final StorageUsageStore usage;
    private final FileStorage storage;

    public TradeImageErasure(TradeImageStore images, StorageUsageStore usage, FileStorage storage) {
        this.images = images;
        this.usage = usage;
        this.storage = storage;
    }

    /** Deletes every image row and the usage row of this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        var deleted = images.deleteAllOf(userId);
        usage.deleteOf(userId);
        TradeImageFiles.deleteFilesAfterCommit(storage, deleted);
        return deleted.size();
    }
}
