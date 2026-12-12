package com.edgefromzero.journal.trade.application;

import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One row of the Trade list: the entry time ({@code openedAt}, null for a planned or cancelled Trade, which shows
 * {@code createdAt}), the executed size, the net result in {@code currency} and the R-multiple (null until closed or
 * without an initial SL), the Setup's name, the Tags and the rule flags (JRN-13: the names of the rules its entry broke);
 * {@code toReview} when it is closed without a Review (JRN-08).
 */
public record TradeListItem(
        UUID id,
        UUID accountId,
        String accountName,
        UUID instrumentId,
        String symbol,
        Direction direction,
        TradeStatus status,
        @Nullable Instant openedAt,
        @Nullable Instant closedAt,
        Instant createdAt,
        @Nullable String size,
        @Nullable String netResult,
        String currency,
        @Nullable String rMultiple,
        @Nullable UUID setupId,
        @Nullable String setupName,
        List<String> tags,
        boolean toReview,
        List<String> ruleFlags) {

    /** The same row with the Tags, read in one query per page. */
    public TradeListItem withTags(List<String> next) {
        return new TradeListItem(
                id,
                accountId,
                accountName,
                instrumentId,
                symbol,
                direction,
                status,
                openedAt,
                closedAt,
                createdAt,
                size,
                netResult,
                currency,
                rMultiple,
                setupId,
                setupName,
                List.copyOf(next),
                toReview,
                ruleFlags);
    }
}
