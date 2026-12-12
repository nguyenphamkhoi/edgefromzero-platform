package com.edgefromzero.journal.share.application;

import com.edgefromzero.journal.facade.SharedTradeView;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SharedTradeView} over {@code journal.shared_trades}: the stored projection's title and HTML, the owner and the
 * status, and nothing else of the journal (B7).
 */
@Component
class SharedTradeViews implements SharedTradeView {

    private final SharedTradeStore store;

    SharedTradeViews(SharedTradeStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SharedTrade> find(UUID shareId) {
        if (shareId == null) {
            return Optional.empty();
        }
        return store.find(shareId)
                .map(share -> new SharedTrade(
                        share.id(),
                        share.userId(),
                        share.projection().title(),
                        share.projection().bodyHtml(),
                        share.status().name()));
    }
}
