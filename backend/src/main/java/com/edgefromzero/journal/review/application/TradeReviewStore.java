package com.edgefromzero.journal.review.application;

import com.edgefromzero.journal.review.domain.TradeReview;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistence of {@code journal.trade_reviews} and the Review's view of the Trade it belongs to (its status). Every
 * method reads or writes only the rows of the given owner.
 */
public interface TradeReviewStore {

    /** The status of the owner's Trade; empty when it does not exist or belongs to another member. */
    Optional<TradeStatus> findTradeStatus(UUID userId, UUID tradeId);

    /**
     * {@link #findTradeStatus}, locking the Trade's row ({@code FOR NO KEY UPDATE}, as JRN-09's Mistakes do) until the
     * transaction ends, so two saves of a Review, or a save and an edit of the Trade, run in turn.
     */
    Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId);

    /** The owner's Review of the Trade; empty when none is written. */
    Optional<TradeReview> find(UUID userId, UUID tradeId);

    /** Writes the Review; a stored one keeps its {@code reviewed_at} and {@code created_at}. */
    void save(TradeReview review);

    /** The ids among {@code tradeIds} that have the owner's Review. */
    Set<UUID> reviewedAmong(UUID userId, Collection<UUID> tradeIds);

    /** Every Review of the owner, oldest review first, for the data export (IDN-12). */
    List<TradeReview> findAllOf(UUID userId);

    /** Deletes every Review of the owner and answers how many (IDN-13). */
    int deleteAllOf(UUID userId);
}
