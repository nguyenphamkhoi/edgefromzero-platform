package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-12: the emailed link is opened. One transaction consumes the token (one conditional {@code UPDATE}, so two
 * parallel requests cannot both win), finds the account's own {@code READY} export and marks it {@code EXPIRED}; the
 * clean-up job deletes the file an hour later. An unknown, used or expired token, a missing export and a missing file
 * all get the same {@code TOKEN_INVALID}, and then the token is not consumed.
 *
 * <p>The returned stream notices a download that was cut: closed before its last byte was read, it marks the export
 * {@code FAILED} (one statement, no transaction), so the 24-hour rule does not count it and the member can ask again.
 */
@Service
public class DownloadExport {

    /** The ZIP to stream; the caller closes {@code content}. */
    public record ExportFile(InputStream content, long size, LocalDate date) {}

    private final ExportStore store;
    private final FileStorage storage;
    private final Clock clock;

    public DownloadExport(ExportStore store, FileStorage storage, Clock clock) {
        this.store = store;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional
    public ExportFile open(String rawToken) {
        var now = clock.instant();
        var grant = store.consumeDownloadToken(OneTimeToken.hash(rawToken), now).orElseThrow(DownloadExport::invalid);
        var export = store.findReady(grant.exportId(), grant.userId(), now).orElseThrow(DownloadExport::invalid);
        if (export.fileKey() == null) {
            throw invalid();
        }
        var key = StorageKey.parse(export.fileKey(), DataExportEvents.KEY_PREFIX);
        if (!storage.exists(key)) {
            throw invalid(); // rolls the token back
        }
        store.expireNow(export.id(), now);
        return new ExportFile(
                new CutDetectingStream(storage.open(key), () -> store.markDownloadFailed(export.id(), clock.instant())),
                storage.size(key),
                export.readyAt().atZone(ZoneOffset.UTC).toLocalDate());
    }

    /** Runs {@code onCut} once when closed before the end of the stream was reached. */
    private static final class CutDetectingStream extends FilterInputStream {

        private final Runnable onCut;
        private boolean ended;
        private boolean closed;

        CutDetectingStream(InputStream in, Runnable onCut) {
            super(in);
            this.onCut = onCut;
        }

        @Override
        public int read() throws IOException {
            var value = super.read();
            ended |= value < 0;
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            var count = super.read(buffer, offset, length);
            ended |= count < 0;
            return count;
        }

        @Override
        public void close() throws IOException {
            try {
                super.close();
            } finally {
                if (!closed) {
                    closed = true;
                    if (!ended) {
                        onCut.run();
                    }
                }
            }
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired.");
    }
}
