package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.image.domain.ImageKind;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Trade image as its owner reads it: {@code contentPath} is the API path of a file's bytes (loaded with the bearer
 * token, never a public URL), {@code externalUrl} the TradingView link; the other one is null. A link has 0 bytes and no
 * size.
 */
public record TradeImageView(
        UUID id,
        UUID tradeId,
        ImageStage stage,
        ImageKind kind,
        @Nullable String contentPath,
        @Nullable String externalUrl,
        @Nullable Integer width,
        @Nullable Integer height,
        long bytes,
        @Nullable String caption,
        Instant createdAt) {

    static TradeImageView of(TradeImage image) {
        return new TradeImageView(
                image.id(),
                image.tradeId(),
                image.stage(),
                image.kind(),
                image.kind() == ImageKind.FILE ? "/api/v1/journal/images/" + image.id() + "/content" : null,
                image.externalUrl(),
                image.width(),
                image.height(),
                image.bytes(),
                image.caption(),
                image.createdAt());
    }
}
