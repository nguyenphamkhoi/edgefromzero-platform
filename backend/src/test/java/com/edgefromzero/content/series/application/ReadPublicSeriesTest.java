package com.edgefromzero.content.series.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.PostSeriesNav;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReadPublicSeriesTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final StubStore store = new StubStore();
    private final ReadPublicSeries reads = new ReadPublicSeries(store);

    private UUID nav(String slug) {
        var id = UUID.randomUUID();
        store.around.add(new SeriesStore.NavRow("basics", "Basics", id, slug, "Title " + slug));
        return id;
    }

    @Test
    void navigationOf_middleLesson_hasPositionTotalPreviousAndNext() {
        nav("one");
        var two = nav("two");
        nav("three");

        var found = reads.navigationOf(two).orElseThrow();

        assertThat(found)
                .isEqualTo(new PostSeriesNav(
                        "basics",
                        "Basics",
                        2,
                        3,
                        new PostSeriesNav.LessonLink("one", "Title one"),
                        new PostSeriesNav.LessonLink("three", "Title three")));
    }

    @Test
    void navigationOf_firstAndLastLesson_haveNoPreviousOrNoNext() {
        var one = nav("one");
        var two = nav("two");

        assertThat(reads.navigationOf(one).orElseThrow().previous()).isNull();
        assertThat(reads.navigationOf(one).orElseThrow().next()).isNotNull();
        assertThat(reads.navigationOf(two).orElseThrow().next()).isNull();
        assertThat(reads.navigationOf(two).orElseThrow().position()).isEqualTo(2);
    }

    @Test
    void navigationOf_postInNoSeriesOrNotAmongPublished_isEmpty() {
        assertThat(reads.navigationOf(UUID.randomUUID())).isEmpty();
        nav("one");
        assertThat(reads.navigationOf(UUID.randomUUID())).isEmpty();
    }

    @Test
    void viewPublicSeries_numbersPublishedLessonsAndUsesTheGotchaErrorAsDisplayTitle() {
        store.series =
                new Series(UUID.randomUUID(), "basics", "Basics", "About", SeriesStatus.ONGOING, List.of(), T0, T0, 0);
        store.published.add(new SeriesStore.PublishedLessonRow(
                UUID.randomUUID(), "a", "Title a", "article", null, "Excerpt a", T0, "word ".repeat(440)));
        store.published.add(new SeriesStore.PublishedLessonRow(
                UUID.randomUUID(), "b", "Title b", "gotcha", "KeyError", "Excerpt b", T0, ""));

        var found = reads.viewPublicSeries("basics");

        assertThat(found.status()).isEqualTo("ongoing");
        assertThat(found.lessons()).extracting(PublicLesson::position).containsExactly(1, 2);
        assertThat(found.lessons().get(0).displayTitle()).isEqualTo("Title a");
        assertThat(found.lessons().get(0).readingMinutes()).isEqualTo(2);
        assertThat(found.lessons().get(1).displayTitle()).isEqualTo("KeyError");
        assertThat(found.lessons().get(1).kind()).isEqualTo("gotcha");
    }

    @Test
    void viewPublicSeries_unknownSlug_isNotFound() {
        assertThatThrownBy(() -> reads.viewPublicSeries("nope"))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    /** Answers the two public reads from lists the test fills; the staff methods are not used here. */
    private static final class StubStore implements SeriesStore {

        private final List<NavRow> around = new ArrayList<>();
        private final List<PublishedLessonRow> published = new ArrayList<>();
        private Series series;

        @Override
        public List<NavRow> publishedLessonsAround(UUID postId) {
            return around.stream().anyMatch(row -> row.postId().equals(postId)) ? around : List.of();
        }

        @Override
        public Optional<Series> findBySlug(String slug) {
            return Optional.ofNullable(series).filter(found -> found.slug().equals(slug));
        }

        @Override
        public List<PublishedLessonRow> publishedLessons(UUID seriesId) {
            return published;
        }

        @Override
        public Optional<Series> findById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Series> lockById(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<UUID> seriesOfPost(UUID postId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean slugTaken(String slug) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void insert(Series series, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void update(Series series, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void saveLessons(Series series, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ListRow> page(int page, int size) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long count() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<LessonRow> lessonsOf(UUID seriesId) {
            throw new UnsupportedOperationException();
        }
    }
}
