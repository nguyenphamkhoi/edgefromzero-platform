package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.image.domain.ImageKind;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Trade images part of the owner's data export (decision 32, JRN-06 §3): the metadata of every image with its stored
 * key or link, oldest first; the files themselves are not copied into the export.
 */
@Component
public class TradeImageExport {

    private final TradeImageStore images;

    public TradeImageExport(TradeImageStore images) {
        this.images = images;
    }

    /** One image as the export writes it. */
    public record ExportedTradeImage(
            UUID id,
            UUID tradeId,
            ImageStage stage,
            ImageKind kind,
            String fileKey,
            String externalUrl,
            long bytes,
            Integer width,
            Integer height,
            String caption,
            Instant createdAt) {

        static ExportedTradeImage of(TradeImage image) {
            return new ExportedTradeImage(
                    image.id(),
                    image.tradeId(),
                    image.stage(),
                    image.kind(),
                    image.fileKey(),
                    image.externalUrl(),
                    image.bytes(),
                    image.width(),
                    image.height(),
                    image.caption(),
                    image.createdAt());
        }
    }

    @Transactional(readOnly = true)
    public List<ExportedTradeImage> imagesOf(UUID userId) {
        return images.findAllOf(userId).stream().map(ExportedTradeImage::of).toList();
    }
}
