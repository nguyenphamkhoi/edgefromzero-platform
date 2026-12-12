package com.edgefromzero.content.post.application;

import com.edgefromzero.common.storage.AfterCommitDeletion;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-07, the job {@code content.image-sweep}'s work: deletes Post images older than 7 days that no Post body, Cover,
 * Revision body or Site page body refers to (Phase 2 decision 47), in batches of 200; each batch is one transaction and
 * the files go after its commit. A second run finds nothing left to delete. Not audited.
 */
@Service
public class ImageSweep {

    public static final int BATCH = 200;
    public static final Duration MIN_AGE = Duration.ofDays(7);

    private final PostImageStore images;
    private final FileStorage storage;
    private final Clock clock;

    public ImageSweep(PostImageStore images, FileStorage storage, Clock clock) {
        this.images = images;
        this.storage = storage;
        this.clock = clock;
    }

    /** One batch; the number of images deleted (fewer than {@link #BATCH}: nothing more to do in this run). */
    @Transactional
    public int sweepBatch() {
        var orphans = images.lockOrphans(clock.instant().minus(MIN_AGE), BATCH);
        if (orphans.isEmpty()) {
            return 0;
        }
        images.delete(orphans.stream().map(PostImageStore.Orphan::id).toList());
        for (var orphan : orphans) {
            AfterCommitDeletion.delete(storage, new StorageKey(orphan.fileKey()));
        }
        return orphans.size();
    }
}
