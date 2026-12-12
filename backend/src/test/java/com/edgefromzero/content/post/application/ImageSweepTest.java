package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.post.FakePostImageStore;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImageSweepTest {

    private static final Instant NOW = Instant.parse("2026-12-13T04:30:00Z");

    @TempDir
    Path root;

    @Test
    void sweepBatch_deletesTheOrphansRowsAndFiles_inBatchesOf200_thenNothing() {
        FileStorage storage = new LocalDiskFileStorage(root);
        var store = new FakePostImageStore();
        var orphans = new ArrayList<PostImageStore.Orphan>();
        for (int i = 0; i < ImageSweep.BATCH + 5; i++) {
            var key = "public/content/2026/orphan-" + i + ".png";
            var row = store.put(key, "someone", 3);
            storage.put(new StorageKey(key), new ByteArrayInputStream(new byte[] {1, 2, 3}), 3);
            orphans.add(new PostImageStore.Orphan(row.id(), key));
        }
        var kept = store.put("public/content/2026/kept.png", "someone", 3);
        store.orphans(orphans);
        var sweep = new ImageSweep(store, storage, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(sweep.sweepBatch()).isEqualTo(ImageSweep.BATCH);
        assertThat(sweep.sweepBatch()).isEqualTo(5);
        assertThat(sweep.sweepBatch()).isZero();

        assertThat(store.all()).containsExactly(kept);
        assertThat(storage.exists(new StorageKey("public/content/2026/orphan-0.png")))
                .isFalse();
        assertThat(storage.exists(new StorageKey("public/content/2026/orphan-204.png")))
                .isFalse();
        assertThat(List.of(ImageSweep.MIN_AGE.toDays())).containsExactly(7L);
    }
}
