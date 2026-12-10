package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.dataexport.domain.ExportRules;
import java.io.UncheckedIOException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Part of job {@code identity.token-cleanup} (IDN-12): a {@code READY} export past {@code expires_at} becomes
 * {@code EXPIRED}, and the ZIP of every {@code EXPIRED} export (expired or downloaded) is deleted one hour
 * ({@link ExportRules#FILE_GRACE}) after it expired, so a download still streaming keeps its file. The file goes first
 * and the key is cleared after, so a failed delete is retried at the next run.
 */
@Component
public class ExportCleanup {

    static final int BATCH = 100;

    private static final Logger log = LoggerFactory.getLogger(ExportCleanup.class);

    /** Rows moved to {@code EXPIRED} and files deleted. */
    public record Deleted(int expired, int files) {}

    private final ExportStore store;
    private final FileStorage storage;
    private final Clock clock;

    public ExportCleanup(ExportStore store, FileStorage storage, Clock clock) {
        this.store = store;
        this.storage = storage;
        this.clock = clock;
    }

    public Deleted cleanUp() {
        var now = clock.instant();
        var expired = store.expireDue(now);
        var files = 0;
        int batch;
        do {
            var rows = store.withFilesToDelete(BATCH, now.minus(ExportRules.FILE_GRACE));
            batch = 0;
            for (var row : rows) {
                try {
                    storage.delete(StorageKey.parse(row.fileKey(), DataExportEvents.KEY_PREFIX));
                    store.clearFileKey(row.id(), clock.instant());
                    batch++;
                } catch (UncheckedIOException e) {
                    log.warn("Could not delete the file of export {}; it is retried at the next run", row.id(), e);
                }
            }
            files += batch;
        } while (batch >= BATCH);
        return new Deleted(expired, files);
    }
}
