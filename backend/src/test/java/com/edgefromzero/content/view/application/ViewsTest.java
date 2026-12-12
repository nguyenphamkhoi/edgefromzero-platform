package com.edgefromzero.content.view.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.facade.PostStats;
import com.edgefromzero.content.view.FakeViewStore;
import com.edgefromzero.content.view.domain.VisitorHash;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CMS-13 without Spring: the ping, the roll-up's arithmetic and batching, and the dashboard figures. */
class ViewsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T23:59:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    private FakeViewStore store;
    private RecordPostView ping;
    private ViewRollup rollup;
    private UUID postId;

    @BeforeEach
    void setUp() {
        store = new FakeViewStore();
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ping = new RecordPostView(store, clock);
        rollup = new ViewRollup(store, clock);
        postId = UUID.randomUUID();
        store.publishedSlugs.put("ticks", postId);
    }

    @Test
    void recordPostView_sameVisitorTwice_oneRawRowOfTheUtcDay() {
        ping.recordPostView("ticks", "198.51.100.7", BROWSER);
        ping.recordPostView("ticks", "198.51.100.7", BROWSER);

        assertThat(store.raw).singleElement().satisfies(row -> {
            assertThat(row.day()).isEqualTo(TODAY);
            assertThat(row.visitorHash())
                    .isEqualTo(VisitorHash.of(store.salts.get(TODAY), TODAY, "198.51.100.7", BROWSER));
        });
    }

    @Test
    void recordPostView_twoVisitors_twoRowsAndOneSalt() {
        ping.recordPostView("ticks", "198.51.100.7", BROWSER);
        ping.recordPostView("ticks", "198.51.100.8", BROWSER);

        assertThat(store.raw).hasSize(2);
        assertThat(store.salts).containsOnlyKeys(TODAY);
    }

    @Test
    void recordPostView_bot_countsNothing() {
        ping.recordPostView("ticks", "198.51.100.7", "Googlebot/2.1");
        ping.recordPostView("ticks", "198.51.100.7", null);

        assertThat(store.raw).isEmpty();
        assertThat(store.salts).isEmpty();
    }

    @Test
    void recordPostView_unknownOrUnpublishedSlug_isNotFound() {
        assertThatThrownBy(() -> ping.recordPostView("draft", "198.51.100.7", BROWSER))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        assertThat(store.raw).isEmpty();
    }

    @Test
    void recordPostView_saltDeletedMeanwhile_countsNothing() {
        store.saltGone = true;

        ping.recordPostView("ticks", "198.51.100.7", BROWSER);

        assertThat(store.raw).isEmpty();
    }

    @Test
    void rollUpBatch_addsEarlierDaysToDailyTotalsAndKeepsToday() {
        store.daily.put(new FakeViewStore.Daily(postId, TODAY.minusDays(1)), 4L);
        store.recordView(postId, TODAY.minusDays(1), "a".repeat(64));
        store.recordView(postId, TODAY.minusDays(1), "b".repeat(64));
        store.recordView(postId, TODAY.minusDays(2), "c".repeat(64));
        store.recordView(postId, TODAY, "d".repeat(64));

        assertThat(rollup.rollUpBatch()).isEqualTo(3);

        assertThat(store.daily)
                .containsEntry(new FakeViewStore.Daily(postId, TODAY.minusDays(1)), 6L)
                .containsEntry(new FakeViewStore.Daily(postId, TODAY.minusDays(2)), 1L);
        assertThat(store.raw).singleElement().extracting(FakeViewStore.Raw::day).isEqualTo(TODAY);
        assertThat(store.totalsOf(java.util.List.of(postId))).containsEntry(postId, 8L);
        assertThat(rollup.rollUpBatch()).isZero();
        assertThat(store.totalsOf(java.util.List.of(postId))).containsEntry(postId, 8L);
    }

    @Test
    void rollUpBatch_takesAtMostOneBatch() {
        for (var i = 0; i < ViewRollup.BATCH + 5; i++) {
            store.recordView(postId, TODAY.minusDays(1), "%064x".formatted(i));
        }

        assertThat(rollup.rollUpBatch()).isEqualTo(ViewRollup.BATCH);
        assertThat(rollup.rollUpBatch()).isEqualTo(5);
        assertThat(store.daily).containsEntry(new FakeViewStore.Daily(postId, TODAY.minusDays(1)), 10_005L);
    }

    @Test
    void deletePastSalts_keepsTodaysSalt() {
        store.salts.put(TODAY.minusDays(1), new byte[32]);
        store.salts.put(TODAY, new byte[32]);

        assertThat(rollup.deletePastSalts()).isEqualTo(1);
        assertThat(store.salts).containsOnlyKeys(TODAY);
    }

    @Test
    void counts_everyStatusWithZeros() {
        store.postsByStatus.put("PUBLISHED", 3L);
        store.postsByStatus.put("IN_REVIEW", 1L);

        assertThat(new ReadPostStats(store).counts()).isEqualTo(new PostStats.PostCounts(0, 1, 0, 3, 0));
    }

    @Test
    void views_rangeIncludesBothEndsAndRawRows() {
        store.daily.put(new FakeViewStore.Daily(postId, TODAY.minusDays(7)), 100L);
        store.daily.put(new FakeViewStore.Daily(postId, TODAY.minusDays(6)), 2L);
        store.daily.put(new FakeViewStore.Daily(UUID.randomUUID(), TODAY.minusDays(1)), 3L);
        store.recordView(postId, TODAY, "a".repeat(64));
        var stats = new ReadPostStats(store);

        assertThat(stats.views(TODAY.minusDays(6), TODAY)).isEqualTo(6);
        assertThatThrownBy(() -> stats.views(TODAY, TODAY.minusDays(1))).isInstanceOf(BusinessException.class);
    }
}
