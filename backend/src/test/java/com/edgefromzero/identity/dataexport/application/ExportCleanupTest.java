package com.edgefromzero.identity.dataexport.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.dataexport.FakeExportStore;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExportCleanupTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeExportStore store = new FakeExportStore();
    private final UUID user = UUID.randomUUID();

    @TempDir
    Path dir;

    private StorageKey ready(LocalDiskFileStorage storage, String name, Instant expiresAt) {
        var id = UUID.randomUUID();
        var key = new StorageKey("private/identity/exports/2026/" + name + ".zip");
        store.insertRequested(id, user, NOW);
        store.markReady(id, key.value(), NOW, expiresAt);
        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);
        return key;
    }

    @Test
    void cleanUp_expiredExport_deletesTheFileAndClearsTheKey() {
        var storage = new LocalDiskFileStorage(dir);
        var expired = ready(storage, "old", NOW.minus(Duration.ofHours(2)));
        var live = ready(storage, "live", NOW.plus(Duration.ofHours(1)));

        var deleted = new ExportCleanup(store, storage, clock).cleanUp();

        assertThat(deleted).isEqualTo(new ExportCleanup.Deleted(1, 1));
        assertThat(storage.exists(expired)).isFalse();
        assertThat(storage.exists(live)).isTrue();
        assertThat(store.rows)
                .filteredOn(r -> r.status() == ExportStatus.EXPIRED)
                .singleElement()
                .satisfies(r -> assertThat(r.fileKey()).isNull());
        assertThat(store.rows).filteredOn(r -> r.status() == ExportStatus.READY).hasSize(1);
    }

    @Test
    void cleanUp_exportDownloadedWithinTheLastHour_keepsTheFileUntilTheGraceIsOver() {
        var storage = new LocalDiskFileStorage(dir);
        var key = ready(storage, "streaming", NOW.plus(Duration.ofHours(5)));
        store.expireNow(store.rows.get(0).id(), NOW.minus(Duration.ofMinutes(5)));
        var cleanup = new ExportCleanup(store, storage, clock);

        assertThat(cleanup.cleanUp()).isEqualTo(new ExportCleanup.Deleted(0, 0));
        assertThat(storage.exists(key)).isTrue();

        clock.advance(Duration.ofMinutes(56));

        assertThat(cleanup.cleanUp()).isEqualTo(new ExportCleanup.Deleted(0, 1));
        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void cleanUp_isIdempotent() {
        var storage = new LocalDiskFileStorage(dir);
        ready(storage, "old", NOW.minus(Duration.ofHours(2)));
        var cleanup = new ExportCleanup(store, storage, clock);
        cleanup.cleanUp();

        assertThat(cleanup.cleanUp()).isEqualTo(new ExportCleanup.Deleted(0, 0));
    }
}
