package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistence of {@code journal.weekly_reviews} and the reads of {@code journal.trades} a review needs. Every method
 * but {@link #membersWithClosedTrades} (the job's paging) reads or writes only the rows of the given owner.
 */
public interface WeeklyReviewStore {

    /** The owner's review of {@code week}; empty when there is none (another Member's included). */
    Optional<WeeklyReview> findOwned(UUID userId, IsoWeek week);

    /** True when the owner has a review of {@code week}. */
    boolean exists(UUID userId, IsoWeek week);

    /** One page of the owner's reviews, newest week first. */
    List<WeeklyReviewSummary> pageOf(UUID userId, int page, int size);

    /** How many reviews the owner has. */
    long count(UUID userId);

    /** Inserts the review; false, and nothing written, when the owner already has one of its week. */
    boolean insert(WeeklyReview review, String actor);

    /**
     * Writes the snapshot, the texts and the completion only when the stored version is {@code expectedVersion}, and
     * raises the version by one; false when it is not.
     */
    boolean update(WeeklyReview review, long expectedVersion, String actor);

    /** The owner's {@code CLOSED} Trades entered in [{@code from}, {@code to}), with their R-multiple and net result. */
    List<WeekSnapshot.WeekTrade> closedTradesBetween(UUID userId, Instant from, Instant to);

    /** The owner's Trades among {@code tradeIds} as links; a deleted Trade (or another Member's) is absent. */
    Map<UUID, TradeLink> tradeLinks(UUID userId, Set<UUID> tradeIds);

    /**
     * At most {@code limit} Members, by id after {@code after} (null: from the first), who have a {@code CLOSED} Trade
     * entered in [{@code from}, {@code to}): the job's candidates.
     */
    List<UUID> membersWithClosedTrades(Instant from, Instant to, UUID after, int limit);

    /** Every review of the owner, newest week first, for the owner's data export (IDN-12). */
    List<ExportedWeeklyReview> findAllOf(UUID userId);

    /** Deletes every review of the owner and answers how many, for the account deletion (IDN-13). */
    int deleteAllOf(UUID userId);
}
