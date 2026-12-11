package com.edgefromzero.content.progress.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.progress.FakeReadingProgressStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CMS-14 without Spring: mark, unmark, the list's filters and paging, export and erasure over the store port. */
class MyReadingProgressTest {

    private static final Instant NOW = Instant.parse("2026-12-12T09:00:00.123456789Z");

    private FakeReadingProgressStore store;
    private MutableClock clock;
    private MyReadingProgress progress;
    private UUID ada;
    private UUID bob;
    private UUID seriesId;

    /** A clock the test moves forward. */
    private static final class MutableClock extends Clock {
        private Instant now = NOW;

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        store = new FakeReadingProgressStore();
        clock = new MutableClock();
        progress = new MyReadingProgress(store, clock);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
        seriesId = UUID.randomUUID();
        store.series.put("risk-basics", seriesId);
    }

    private static void assertNotFound(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void markPostRead_twice_keepsTheFirstTimeInMicroseconds() {
        var post = store.post("stops", "PUBLISHED", null);

        progress.markPostRead(ada, post);
        clock.now = NOW.plus(Duration.ofHours(1));
        progress.markPostRead(ada, post);

        assertThat(store.rows)
                .containsExactly(java.util.Map.entry(
                        new FakeReadingProgressStore.Key(ada, post), Instant.parse("2026-12-12T09:00:00.123456Z")));
    }

    @Test
    void markPostRead_notPublishedOrUnknown_isNotFound() {
        var draft = store.post("draft", "DRAFT", null);
        var unpublished = store.post("gone", "UNPUBLISHED", null);

        assertNotFound(() -> progress.markPostRead(ada, draft));
        assertNotFound(() -> progress.markPostRead(ada, unpublished));
        assertNotFound(() -> progress.markPostRead(ada, UUID.randomUUID()));
        assertThat(store.rows).isEmpty();
    }

    @Test
    void markPostUnread_markedOrNever_removesOnlyTheMembersRow() {
        var post = store.post("stops", "PUBLISHED", null);
        progress.markPostRead(ada, post);
        progress.markPostRead(bob, post);

        progress.markPostUnread(ada, post);
        progress.markPostUnread(ada, post);

        assertThat(store.rows).containsOnlyKeys(new FakeReadingProgressStore.Key(bob, post));
    }

    @Test
    void markPostUnread_unpublishedPost_isAllowed_unknownIdIsNotFound() {
        var post = store.post("stops", "PUBLISHED", null);
        progress.markPostRead(ada, post);
        store.posts.put(post, new FakeReadingProgressStore.FakePost("stops", "UNPUBLISHED", null));

        progress.markPostUnread(ada, post);

        assertThat(store.rows).isEmpty();
        assertNotFound(() -> progress.markPostUnread(ada, UUID.randomUUID()));
    }

    @Test
    void listMyReadingProgress_filtersBySeriesAndPost_newestFirst_ownRowsOnly() {
        var lesson1 = store.post("lesson-1", "PUBLISHED", seriesId);
        var lesson2 = store.post("lesson-2", "PUBLISHED", seriesId);
        var alone = store.post("alone", "PUBLISHED", null);
        progress.markPostRead(ada, lesson1);
        clock.now = NOW.plusSeconds(10);
        progress.markPostRead(ada, alone);
        clock.now = NOW.plusSeconds(20);
        progress.markPostRead(ada, lesson2);
        progress.markPostRead(bob, lesson1);

        var all = progress.listMyReadingProgress(ada, null, null, 0, 100);
        var series = progress.listMyReadingProgress(ada, "risk-basics", null, 0, 100);
        var one = progress.listMyReadingProgress(ada, null, alone, 0, 100);

        assertThat(all.items())
                .extracting(ReadingProgressItem::postSlug)
                .containsExactly("lesson-2", "alone", "lesson-1");
        assertThat(all.total()).isEqualTo(3);
        assertThat(series.items()).extracting(ReadingProgressItem::postSlug).containsExactly("lesson-2", "lesson-1");
        assertThat(one.items()).singleElement().satisfies(item -> {
            assertThat(item.postId()).isEqualTo(alone);
            assertThat(item.readAt()).isEqualTo(Instant.parse("2026-12-12T09:00:10.123456Z"));
        });
        assertThat(progress.listMyReadingProgress(bob, null, null, 0, 100).items())
                .extracting(ReadingProgressItem::postId)
                .containsExactly(lesson1);
    }

    @Test
    void listMyReadingProgress_unpublishedLater_isHiddenUntilPublishedAgain() {
        var post = store.post("stops", "PUBLISHED", null);
        progress.markPostRead(ada, post);

        store.posts.put(post, new FakeReadingProgressStore.FakePost("stops", "UNPUBLISHED", null));
        assertThat(progress.listMyReadingProgress(ada, null, null, 0, 100).total())
                .isZero();
        store.posts.put(post, new FakeReadingProgressStore.FakePost("stops", "PUBLISHED", null));

        assertThat(progress.listMyReadingProgress(ada, null, null, 0, 100).items())
                .singleElement()
                .extracting(ReadingProgressItem::readAt)
                .isEqualTo(Instant.parse("2026-12-12T09:00:00.123456Z"));
    }

    @Test
    void listMyReadingProgress_pages() {
        for (var i = 0; i < 3; i++) {
            clock.now = NOW.plusSeconds(i);
            progress.markPostRead(ada, store.post("p" + i, "PUBLISHED", null));
        }

        var second = progress.listMyReadingProgress(ada, null, null, 1, 2);

        assertThat(second.items()).extracting(ReadingProgressItem::postSlug).containsExactly("p0");
        assertThat(second.page()).isEqualTo(1);
        assertThat(second.size()).isEqualTo(2);
        assertThat(second.total()).isEqualTo(3);
    }

    @Test
    void listMyReadingProgress_badPaging_isValidationFailed() {
        for (var paging : new int[][] {{-1, 10}, {0, 0}, {0, 101}}) {
            assertThatThrownBy(() -> progress.listMyReadingProgress(ada, null, null, paging[0], paging[1]))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void listMyReadingProgress_unknownSeries_isNotFound() {
        assertNotFound(() -> progress.listMyReadingProgress(ada, "nope", null, 0, 100));
    }

    @Test
    void exportAndErasure_coverEveryRowOfTheMemberOnly() {
        var published = store.post("stops", "PUBLISHED", null);
        var later = store.post("later", "PUBLISHED", null);
        progress.markPostRead(ada, published);
        clock.now = NOW.plusSeconds(5);
        progress.markPostRead(ada, later);
        progress.markPostRead(bob, published);
        store.posts.put(later, new FakeReadingProgressStore.FakePost("later", "UNPUBLISHED", null));

        assertThat(new ReadingProgressExport(store).progressOf(ada))
                .extracting(ReadingProgressExport.ExportedReadingProgress::postSlug)
                .containsExactly("stops", "later");

        var erasure = new ReadingProgressErasure(store);
        assertThat(erasure.eraseMember(ada)).isEqualTo(2);
        assertThat(erasure.eraseMember(ada)).isZero();
        assertThat(store.rows).containsOnlyKeys(new FakeReadingProgressStore.Key(bob, published));
    }
}
