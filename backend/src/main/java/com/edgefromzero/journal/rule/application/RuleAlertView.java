package com.edgefromzero.journal.rule.application;

import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One Rule alert of the list: the rule, its limit when the Trade was entered, when the alert was written, and how the
 * Trade turned out so far (its current status, net result in the account's currency and R-multiple; a later exit
 * changes them).
 */
public record RuleAlertView(UUID id, Rule rule, int limit, Instant createdAt, AlertedTrade trade) {

    /** The Trade of an alert as it is now. */
    public record AlertedTrade(
            UUID id,
            String symbol,
            Direction direction,
            Instant openedAt,
            TradeStatus status,
            @Nullable String netResult,
            String currency,
            @Nullable String rMultiple) {}
}
