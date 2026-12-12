package com.edgefromzero.journal.image.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One screenshot of a Trade (JRN-06): exactly one of {@code fileKey} (an uploaded file of {@code bytes}, {@code width}
 * by {@code height}) and {@code externalUrl} (a TradingView snapshot link, 0 bytes, no size). Only the stage and the
 * caption change after it is added.
 */
public record TradeImage(
        UUID id,
        UUID userId,
        UUID tradeId,
        ImageStage stage,
        String fileKey,
        String externalUrl,
        long bytes,
        Integer width,
        Integer height,
        String caption,
        Instant createdAt,
        Instant updatedAt) {

    /** At most 20 images (files and links together) per Trade (JRN-06 §3). */
    public static final int MAX_PER_TRADE = 20;

    public TradeImage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(tradeId, "tradeId");
        Objects.requireNonNull(stage, "stage");
        if ((fileKey == null) == (externalUrl == null)) {
            throw new IllegalArgumentException("Exactly one of fileKey and externalUrl");
        }
        if (fileKey != null && (bytes <= 0 || width == null || height == null || width <= 0 || height <= 0)) {
            throw new IllegalArgumentException("A file needs its bytes and size");
        }
        if (externalUrl != null && (bytes != 0 || width != null || height != null)) {
            throw new IllegalArgumentException("A link has no bytes or size");
        }
    }

    /** An uploaded, re-encoded file stored under {@code fileKey}. */
    public static TradeImage file(
            UUID id,
            UUID userId,
            UUID tradeId,
            ImageStage stage,
            String fileKey,
            long bytes,
            int width,
            int height,
            String caption,
            Instant now) {
        return new TradeImage(
                id, userId, tradeId, stage, fileKey, null, bytes, width, height, Caption.of(caption), now, now);
    }

    /** A TradingView snapshot link; anything else is refused. */
    public static TradeImage link(
            UUID id, UUID userId, UUID tradeId, ImageStage stage, String url, String caption, Instant now) {
        var link = TradingViewLink.of(url).orElseThrow(TradingViewLinkInvalidException::new);
        return new TradeImage(id, userId, tradeId, stage, null, link, 0, null, null, Caption.of(caption), now, now);
    }

    public ImageKind kind() {
        return fileKey != null ? ImageKind.FILE : ImageKind.LINK;
    }

    /** The same image at another stage or with another caption. */
    public TradeImage edited(ImageStage newStage, String newCaption, Instant now) {
        Objects.requireNonNull(newStage, "newStage");
        return new TradeImage(
                id,
                userId,
                tradeId,
                newStage,
                fileKey,
                externalUrl,
                bytes,
                width,
                height,
                Caption.of(newCaption),
                createdAt,
                now);
    }
}
