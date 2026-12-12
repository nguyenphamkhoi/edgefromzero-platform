package com.edgefromzero.journal.share.application;

import com.edgefromzero.journal.share.domain.ShareStatus;
import com.edgefromzero.journal.share.domain.SharedTrade;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Shared trade as its owner reads it: the post's title, the status and times, and the forum Thread once it exists and
 * while it is visible.
 *
 * @param tradeId null once the Trade is deleted
 * @param thread null until the forum created the Thread, and when it is hidden
 */
public record TradeShareView(
        UUID id,
        @Nullable UUID tradeId,
        String title,
        ShareStatus status,
        Instant sharedAt,
        @Nullable Instant unsharedAt,
        @Nullable SharedThreadLink thread) {

    /** The forum Thread's address: {@code /forum/t/<number>/<slug>}. */
    public record SharedThreadLink(long number, String slug) {}

    static TradeShareView of(SharedTrade share, @Nullable SharedThreadLink thread) {
        return new TradeShareView(
                share.id(),
                share.tradeId(),
                share.projection().title(),
                share.status(),
                share.sharedAt(),
                share.unsharedAt(),
                thread);
    }
}
