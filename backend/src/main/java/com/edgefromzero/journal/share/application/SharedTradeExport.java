package com.edgefromzero.journal.share.application;

import com.edgefromzero.journal.share.domain.SharedTrade;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** JRN-15's part of the data export: each Shared trade with its projection, status and times, newest first. */
@Component
public class SharedTradeExport {

    private final SharedTradeStore store;

    public SharedTradeExport(SharedTradeStore store) {
        this.store = store;
    }

    /** One exported Shared trade; {@code tradeId} and {@code unsharedAt} may be null. */
    public record ExportedShare(
            UUID id,
            UUID tradeId,
            String title,
            String bodyHtml,
            List<String> imageKeys,
            String status,
            Instant sharedAt,
            Instant unsharedAt) {

        static ExportedShare of(SharedTrade share) {
            return new ExportedShare(
                    share.id(),
                    share.tradeId(),
                    share.projection().title(),
                    share.projection().bodyHtml(),
                    share.projection().imageKeys(),
                    share.status().name(),
                    share.sharedAt(),
                    share.unsharedAt());
        }
    }

    @Transactional(readOnly = true)
    public List<ExportedShare> sharesOf(UUID userId) {
        return store.findAllOf(userId).stream().map(ExportedShare::of).toList();
    }
}
