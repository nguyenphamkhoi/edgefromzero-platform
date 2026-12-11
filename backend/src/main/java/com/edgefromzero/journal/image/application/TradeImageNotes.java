package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.importing.application.TradesWithNotes;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** JRN-06's part of the undo confirmation of an import (decision 15): the Trades that hold an image or a link. */
@Component
class TradeImageNotes implements TradesWithNotes {

    private final TradeImageStore images;

    TradeImageNotes(TradeImageStore images) {
        this.images = images;
    }

    @Override
    public Set<UUID> withNotes(UUID userId, Collection<UUID> tradeIds) {
        return images.tradesWithImages(userId, tradeIds);
    }
}
