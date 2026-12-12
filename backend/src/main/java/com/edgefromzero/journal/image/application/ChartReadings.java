package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.image.domain.ImageKind;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

/**
 * JRN-07: reads the symbol, timeframe, direction, prices and time from a member's screenshot through the
 * {@link ChartImageReader} port (ADR 0019, Phase 3 plan decision 20). The owner is checked before the file is opened;
 * the reading is answered and never stored, nor written into a Trade or a Plan. Not transactional on purpose: the OCR
 * process runs for up to 20 seconds, so no transaction or row lock is held while it runs (the reads before it are single
 * statements). Not audited, no event.
 */
@Service
public class ChartReadings {

    /** Seconds a busy answer asks the client to wait, the reader's own wait for a free slot. */
    public static final long BUSY_RETRY_AFTER_SECONDS = 5;

    private final TradeImageStore images;
    private final ChartReadingContextStore context;
    private final FileStorage storage;
    private final ChartImageReader reader;

    public ChartReadings(
            TradeImageStore images, ChartReadingContextStore context, FileStorage storage, ChartImageReader reader) {
        this.images = images;
        this.context = context;
        this.storage = storage;
        this.reader = reader;
    }

    /** Whether this server reads chart images. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    public ChartReaderStatusView getChartReaderStatus() {
        return new ChartReaderStatusView(reader.available());
    }

    /**
     * Reads the caller's image file. Errors: {@code 404 IMAGE_NOT_FOUND} (another member's image too, whatever the
     * caller's roles, or a missing file), {@code 409 CHART_READER_UNAVAILABLE}, {@code 409 IMAGE_NOT_READABLE} (a
     * TradingView link), {@code 429 CHART_READER_BUSY} with {@code Retry-After: 5}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    public ChartReadingView readTradeImage(UUID member, UUID id) {
        var image = images.findOwned(member, id).orElseThrow(ChartReadings::imageNotFound);
        if (!reader.available()) {
            throw new BusinessException(
                    ChartReaderErrorCode.CHART_READER_UNAVAILABLE, "The chart reader is not available on this server.");
        }
        if (image.kind() != ImageKind.FILE) {
            throw new BusinessException(
                    ChartReaderErrorCode.IMAGE_NOT_READABLE, "A TradingView link cannot be read; upload the image.");
        }
        var offset = context.serverOffsetMinutesOf(member, image.tradeId()).orElseThrow(ChartReadings::imageNotFound);
        var symbols = context.instrumentSymbolsOf(member);
        var key = StorageKey.parse(image.fileKey(), TradeImages.KEY_PREFIX);
        if (key.area() != Area.PRIVATE) {
            throw imageNotFound();
        }
        var contentType = key.value().endsWith(".png") ? "image/png" : "image/jpeg";
        try (var content = open(key)) {
            var reading = reader.read(new StoredImage(content, contentType, image.bytes(), symbols));
            return ChartReadingView.of(reading, offset);
        } catch (ChartReaderBusyException busy) {
            throw new RateLimitedException(
                    ChartReaderErrorCode.CHART_READER_BUSY,
                    "The chart reader is busy; try again in a few seconds.",
                    BUSY_RETRY_AFTER_SECONDS);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not close the image", e);
        }
    }

    private InputStream open(StorageKey key) {
        try {
            return storage.open(key);
        } catch (BusinessException missing) {
            if (missing.errorCode() == CommonErrorCode.NOT_FOUND) {
                throw imageNotFound();
            }
            throw missing;
        }
    }

    private static BusinessException imageNotFound() {
        return new BusinessException(ImageErrorCode.IMAGE_NOT_FOUND, "Image not found.");
    }
}
