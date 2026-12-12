package com.edgefromzero.journal.share.application;

import java.util.List;
import java.util.UUID;

/**
 * The exact post a share would create (nothing stored): the title and the body HTML the forum would show, without the
 * image elements, and the chosen images, which the page shows from the private originals.
 */
public record TradeSharePreview(String title, String bodyHtml, List<SharePreviewImage> images) {

    public TradeSharePreview {
        images = List.copyOf(images);
    }

    /** A chosen image and its stage. */
    public record SharePreviewImage(UUID imageId, String stage) {}
}
