package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.analytics.application.TradeAnalytics;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The snapshot of a week and the creation of a due Weekly review (JRN-11). The figures are JRN-10's computation
 * ({@link TradeAnalytics#statisticsOf}) over the {@code CLOSED} Trades entered in the week's bounds, the same Trades'
 * R-multiples and net results choose the best and worst Trade ({@link WeekSnapshot}).
 */
@Component
public class WeeklyReviewCreation {

    /** The actor written in {@code created_by} of a review the job creates. */
    static final String SYSTEM = "system";

    private final WeeklyReviewStore store;
    private final TradeAnalytics analytics;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public WeeklyReviewCreation(
            WeeklyReviewStore store, TradeAnalytics analytics, OutboxPublisher outbox, Clock clock) {
        this.store = store;
        this.analytics = analytics;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** The snapshot of {@code owner}'s week [{@code from}, {@code to}), JRN-10's weekdays and hours in {@code zone}. */
    WeekSnapshot snapshotOf(UUID owner, Instant from, Instant to, ZoneId zone) {
        return snapshotOf(owner, from, to, zone, store.closedTradesBetween(owner, from, to));
    }

    private WeekSnapshot snapshotOf(
            UUID owner, Instant from, Instant to, ZoneId zone, List<WeekSnapshot.WeekTrade> trades) {
        var filter = new TradeFilter(Set.of(), null, null, TradeStatus.CLOSED, null, from, to);
        return WeekSnapshot.of(analytics.statisticsOf(owner, filter, zone), trades);
    }

    /**
     * The job's creation of {@code owner}'s review of {@code week} in {@code zone}, in its own transaction with its
     * {@code journal.weekly-review.due} outbox row. Nothing, and empty, when the week has no Closed trade of the owner
     * or when the owner already has its review (a second run, a second instance: {@code weekly_reviews_user_week_uq}).
     */
    @Transactional
    public Optional<WeeklyReview> createDue(UUID owner, IsoWeek week, ZoneId zone) {
        var from = week.start(zone);
        var to = week.end(zone);
        var trades = store.closedTradesBetween(owner, from, to);
        if (trades.isEmpty()) {
            return Optional.empty();
        }
        var review = WeeklyReview.create(
                Ids.newId(), owner, week, from, to, snapshotOf(owner, from, to, zone, trades), clock.instant());
        if (!store.insert(review, SYSTEM)) {
            return Optional.empty();
        }
        outbox.publish(
                "journal",
                WeeklyReviewDue.TYPE,
                WeeklyReviewDue.VERSION,
                new WeeklyReviewDue(review.id(), owner, week.toString()));
        return Optional.of(review);
    }
}
