package com.edgefromzero.journal.weeklyreview.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.analytics.application.AnalyticsQuery;
import com.edgefromzero.journal.analytics.application.TradeAnalytics;
import com.edgefromzero.journal.analytics.domain.ClosedTrade;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.weeklyreview.FakeWeeklyReviewStore;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** JRN-11's application rules with in-memory stores: the job's creation, the owner's endpoints and their checks. */
class WeeklyReviewsTest {

    private static final ZoneId LOS_ANGELES = ZoneId.of("America/Los_Angeles");
    private static final ZoneId HO_CHI_MINH = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Wednesday of 2026-W50 (7 to 14 December), 10:00 UTC. */
    private static final Instant WEDNESDAY = Instant.parse("2026-12-09T10:00:00Z");

    private final FakeWeeklyReviewStore store = new FakeWeeklyReviewStore();
    private final List<ClosedTrade> closed = new ArrayList<>();
    private final HashMap<UUID, ZoneId> zoneRows = new HashMap<>();
    private final MemberTimeZones zones = ids -> {
        var result = new HashMap<UUID, ZoneId>();
        ids.forEach(id -> result.put(id, zoneRows.getOrDefault(id, ZoneOffset.UTC)));
        return result;
    };
    private final AnalyticsQuery query = (userId, filter, limit) -> {
        assertThat(filter.status()).isEqualTo(TradeStatus.CLOSED);
        return closed.stream()
                .filter(t ->
                        !t.openedAt().isBefore(filter.from()) && t.openedAt().isBefore(filter.to()))
                .limit(limit)
                .toList();
    };
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-14T12:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    private WeeklyReviewCreation creation;
    private WeeklyReviews reviews;
    private DueWeeklyReviews due;
    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        creation = new WeeklyReviewCreation(store, new TradeAnalytics(query, zones), outbox, clock);
        reviews = new WeeklyReviews(store, creation, zones, clock);
        due = new DueWeeklyReviews(store, zones, creation, clock);
    }

    private UUID trade(UUID owner, Instant openedAt, String r, String net) {
        var id = UUID.randomUUID();
        var rMultiple = r == null ? null : new BigDecimal(r);
        closed.add(new ClosedTrade(
                id,
                openedAt,
                openedAt.plusSeconds(1800),
                new BigDecimal(net),
                rMultiple,
                "USD",
                null,
                null,
                UUID.randomUUID(),
                "XAUUSD",
                List.of()));
        store.trades.add(new FakeWeeklyReviewStore.Entered(
                owner, openedAt, new WeekSnapshot.WeekTrade(id, rMultiple, new BigDecimal(net))));
        return id;
    }

    private static ErrorCode code(Throwable thrown) {
        return ((BusinessException) thrown).errorCode();
    }

    // --- the job

    @Test
    void run_afterLocalMonday0600_createsThePreviousWeeksReviewAndTheEvent() {
        var best = trade(ada, WEDNESDAY, "2", "200");
        var worst = trade(ada, WEDNESDAY.plusSeconds(3600), "-1", "-100");
        trade(ada, Instant.parse("2026-12-14T07:00:00Z"), "3", "300"); // this week: not part of W50

        var created = due.run(Instant.parse("2026-12-14T06:00:00Z"));

        assertThat(created).isEqualTo(1);
        var review = store.findOwned(ada, new IsoWeek(2026, 50)).orElseThrow();
        assertThat(review.weekStart()).isEqualTo(Instant.parse("2026-12-07T00:00:00Z"));
        assertThat(review.weekEnd()).isEqualTo(Instant.parse("2026-12-14T00:00:00Z"));
        assertThat(review.snapshot().figures().tradeCount()).isEqualTo(2);
        assertThat(review.snapshot().figures().totalR()).isEqualTo("1.0000");
        assertThat(review.snapshot().bestTradeId()).isEqualTo(best);
        assertThat(review.snapshot().worstTradeId()).isEqualTo(worst);
        assertThat(review.createdAt()).isEqualTo(now.get());
        verify(outbox)
                .publish(
                        "journal",
                        WeeklyReviewDue.TYPE,
                        WeeklyReviewDue.VERSION,
                        new WeeklyReviewDue(review.id(), ada, "2026-W50"));
    }

    @Test
    void run_beforeLocalMonday0600_createsNothing() {
        trade(ada, WEDNESDAY, "1", "100");

        assertThat(due.run(Instant.parse("2026-12-14T05:59:00Z"))).isZero();

        assertThat(store.reviews).isEmpty();
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void run_secondRun_createsNothingMore() {
        trade(ada, WEDNESDAY, "1", "100");
        due.run(Instant.parse("2026-12-14T06:00:00Z"));

        assertThat(due.run(Instant.parse("2026-12-14T07:00:00Z"))).isZero();

        assertThat(store.reviews).hasSize(1);
        verify(outbox, times(1)).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void run_membersInOtherZones_eachWhenTheirMondayMorningComes() {
        zoneRows.put(ada, LOS_ANGELES);
        zoneRows.put(bob, HO_CHI_MINH);
        trade(ada, Instant.parse("2026-12-13T20:00:00Z"), "1", "100"); // Sunday 12:00 in Los Angeles: W50
        trade(bob, Instant.parse("2026-12-07T01:00:00Z"), "1", "100"); // Monday 08:00 in Ho Chi Minh City: W50

        assertThat(due.run(Instant.parse("2026-12-13T23:00:00Z"))).isEqualTo(1); // Monday 06:00 in Ho Chi Minh City
        assertThat(store.exists(bob, new IsoWeek(2026, 50))).isTrue();
        assertThat(store.exists(ada, new IsoWeek(2026, 50))).isFalse();

        assertThat(due.run(Instant.parse("2026-12-14T14:00:00Z"))).isEqualTo(1); // Monday 06:00 in Los Angeles
        var adas = store.findOwned(ada, new IsoWeek(2026, 50)).orElseThrow();
        assertThat(adas.weekStart()).isEqualTo(Instant.parse("2026-12-07T08:00:00Z"));
        assertThat(adas.snapshot().figures().tradeCount()).isEqualTo(1);
    }

    @Test
    void run_memberWhoseTradesAreOutsideThePreviousWeek_getsNothing() {
        trade(ada, Instant.parse("2026-12-03T10:00:00Z"), "1", "100"); // W49: in the look-back, not in W50

        assertThat(due.run(Instant.parse("2026-12-14T06:00:00Z"))).isZero();
        assertThat(store.reviews).isEmpty();
    }

    @Test
    void run_moreMembersThanOneBatch_pagesThroughAll() {
        for (int i = 0; i < DueWeeklyReviews.BATCH + 5; i++) {
            trade(UUID.randomUUID(), WEDNESDAY, "1", "10");
        }

        assertThat(due.run(Instant.parse("2026-12-14T06:00:00Z"))).isEqualTo(DueWeeklyReviews.BATCH + 5);
    }

    @Test
    void createDue_existingReview_writesNoEvent() {
        trade(ada, WEDNESDAY, "1", "100");
        reviews.createWeeklyReview(ada, "2026-W50");

        assertThat(creation.createDue(ada, new IsoWeek(2026, 50), ZoneOffset.UTC))
                .isEmpty();
        verify(outbox, never()).publish(anyString(), eq(WeeklyReviewDue.TYPE), anyInt(), any());
    }

    // --- the owner's endpoints

    @Test
    void createWeeklyReview_endedWeek_hasTheSnapshotAndNoEvent() {
        var only = trade(ada, WEDNESDAY, "1.5", "150");

        var view = reviews.createWeeklyReview(ada, "2026-W50");

        assertThat(view.review().week()).isEqualTo(new IsoWeek(2026, 50));
        assertThat(view.review().snapshot().bestTradeId()).isEqualTo(only);
        assertThat(view.review().snapshot().worstTradeId()).isEqualTo(only);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void createWeeklyReview_weekNotEndedInTheMembersZone_isRefused() {
        zoneRows.put(ada, LOS_ANGELES);
        now.set(Instant.parse("2026-12-14T07:00:00Z")); // still Sunday 23:00 in Los Angeles

        assertThatThrownBy(() -> reviews.createWeeklyReview(ada, "2026-W50"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> reviews.createWeeklyReview(ada, "2026-W51"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void createWeeklyReview_existingOrMalformedWeek_isRefused() {
        reviews.createWeeklyReview(ada, "2026-W49");

        assertThatThrownBy(() -> reviews.createWeeklyReview(ada, "2026-W49"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(WeeklyReviewErrorCode.WEEKLY_REVIEW_EXISTS));
        assertThatThrownBy(() -> reviews.createWeeklyReview(ada, "2027-W53"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> reviews.createWeeklyReview(ada, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void getMyWeeklyReview_anotherMembersOrMissing_isNotFound_linksAreRead() {
        var best = trade(ada, WEDNESDAY, "1", "100");
        store.links.put(best, new TradeLink(best, "XAUUSD", Direction.LONG, BigDecimal.ONE, new BigDecimal("100")));
        reviews.createWeeklyReview(ada, "2026-W50");

        var view = reviews.getMyWeeklyReview(ada, "2026-W50");

        assertThat(view.links()).containsKey(best);
        assertThatThrownBy(() -> reviews.getMyWeeklyReview(bob, "2026-W50"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(WeeklyReviewErrorCode.WEEKLY_REVIEW_NOT_FOUND));
        assertThatThrownBy(() -> reviews.getMyWeeklyReview(ada, "2026-W49"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(WeeklyReviewErrorCode.WEEKLY_REVIEW_NOT_FOUND));
        assertThatThrownBy(() -> reviews.getMyWeeklyReview(ada, "W50"))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void updateWeeklyReview_completeThenReopen_withVersionChecks() {
        reviews.createWeeklyReview(ada, "2026-W50");

        var completed = reviews.updateWeeklyReview(ada, "2026-W50", " Calm week ", "Fewer trades", true, 0);

        assertThat(completed.review().completedAt()).isEqualTo(now.get());
        assertThat(completed.review().notes().notes()).isEqualTo("Calm week");
        assertThat(completed.review().version()).isEqualTo(1);
        assertThatThrownBy(() -> reviews.updateWeeklyReview(ada, "2026-W50", null, null, false, 0))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.CONFLICT));
        var reopened = reviews.updateWeeklyReview(ada, "2026-W50", "Calm week", "Fewer trades", false, 1);
        assertThat(reopened.review().completedAt()).isNull();
        assertThat(reopened.review().version()).isEqualTo(2);
        var unchanged = reviews.updateWeeklyReview(ada, "2026-W50", "Calm week", "Fewer trades", false, 2);
        assertThat(unchanged.review().version()).isEqualTo(2);
    }

    @Test
    void updateWeeklyReview_tooLongText_isValidationFailed() {
        reviews.createWeeklyReview(ada, "2026-W50");

        assertThatThrownBy(() -> reviews.updateWeeklyReview(ada, "2026-W50", "x".repeat(4001), null, false, 0))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void recomputeWeeklyReview_openReview_takesTheNewTrades_completedIsRefused() {
        trade(ada, WEDNESDAY, "1", "100");
        reviews.createWeeklyReview(ada, "2026-W50");
        var late = trade(ada, WEDNESDAY.plusSeconds(7200), "4", "400");

        var recomputed = reviews.recomputeWeeklyReview(ada, "2026-W50", 0);

        assertThat(recomputed.review().snapshot().figures().tradeCount()).isEqualTo(2);
        assertThat(recomputed.review().snapshot().bestTradeId()).isEqualTo(late);
        assertThat(recomputed.review().version()).isEqualTo(1);
        assertThatThrownBy(() -> reviews.recomputeWeeklyReview(ada, "2026-W50", 0))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.CONFLICT));
        reviews.updateWeeklyReview(ada, "2026-W50", null, null, true, 1);
        assertThatThrownBy(() -> reviews.recomputeWeeklyReview(ada, "2026-W50", 2))
                .satisfies(e -> assertThat(code(e)).isEqualTo(WeeklyReviewErrorCode.WEEKLY_REVIEW_COMPLETED));
        assertThatThrownBy(() -> reviews.recomputeWeeklyReview(bob, "2026-W50", 2))
                .satisfies(e -> assertThat(code(e)).isEqualTo(WeeklyReviewErrorCode.WEEKLY_REVIEW_NOT_FOUND));
    }

    @Test
    void listMyWeeklyReviews_newestWeekFirst_pageChecked() {
        reviews.createWeeklyReview(ada, "2026-W48");
        reviews.createWeeklyReview(ada, "2026-W50");
        reviews.createWeeklyReview(bob, "2026-W49");

        var page = reviews.listMyWeeklyReviews(ada, 0, 20);

        assertThat(page.items()).extracting(WeeklyReviewSummary::isoWeek).containsExactly("2026-W50", "2026-W48");
        assertThat(page.total()).isEqualTo(2);
        assertThatThrownBy(() -> reviews.listMyWeeklyReviews(ada, 0, 101))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> reviews.listMyWeeklyReviews(ada, -1, 20))
                .satisfies(e -> assertThat(code(e)).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void exportAndErasure_ownRowsOnly() {
        reviews.createWeeklyReview(ada, "2026-W50");
        reviews.createWeeklyReview(bob, "2026-W50");

        assertThat(new WeeklyReviewExport(store).weeklyReviewsOf(ada))
                .singleElement()
                .satisfies(r -> assertThat(r.isoWeek()).isEqualTo("2026-W50"));
        assertThat(new WeeklyReviewErasure(store).eraseOf(ada)).isEqualTo(1);
        assertThat(new WeeklyReviewErasure(store).eraseOf(ada)).isZero();
        assertThat(store.exists(bob, new IsoWeek(2026, 50))).isTrue();
    }
}
