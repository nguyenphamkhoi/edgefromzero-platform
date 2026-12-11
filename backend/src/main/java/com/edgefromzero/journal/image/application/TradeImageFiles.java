package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.storage.AfterCommitDeletion;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.image.domain.TradeImage;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/** What follows the deletion of image rows: their bytes leave the usage now, their files after the commit. */
final class TradeImageFiles {

    private TradeImageFiles() {}

    static void release(
            StorageUsageStore usage, FileStorage storage, UUID member, Collection<TradeImage> deleted, Instant now) {
        var bytes = deleted.stream().mapToLong(TradeImage::bytes).sum();
        if (bytes > 0) {
            usage.subtract(member, bytes, now);
        }
        deleteFilesAfterCommit(storage, deleted);
    }

    static void deleteFilesAfterCommit(FileStorage storage, Collection<TradeImage> deleted) {
        deleted.stream()
                .filter(image -> image.fileKey() != null)
                .forEach(image ->
                        AfterCommitDeletion.delete(storage, StorageKey.parse(image.fileKey(), TradeImages.KEY_PREFIX)));
    }
}
