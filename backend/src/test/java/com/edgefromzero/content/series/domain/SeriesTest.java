package com.edgefromzero.content.series.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SeriesTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T1 = T0.plus(Duration.ofMinutes(1));

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();
    private final UUID d = UUID.randomUUID();

    private static Series empty() {
        return Series.create(UUID.randomUUID(), null, "Risk basics", "", SeriesStatus.ONGOING, T0);
    }

    private static List<UUID> order(Series series) {
        return series.lessons().stream().map(Lesson::postId).toList();
    }

    private Series abc() {
        return empty().place(a, 1, T0).place(b, 2, T0).place(c, 3, T0);
    }

    // --- create, edit, field rules

    @Test
    void create_withoutSlug_takesTheTitlesSlugAndTrimsFields() {
        var series = Series.create(
                UUID.randomUUID(), null, "  Risk & Sizing 101  ", "  Why size?  ", SeriesStatus.COMPLETED, T0);

        assertThat(series.slug()).isEqualTo("risk-sizing-101");
        assertThat(series.title()).isEqualTo("Risk & Sizing 101");
        assertThat(series.description()).isEqualTo("Why size?");
        assertThat(series.status()).isEqualTo(SeriesStatus.COMPLETED);
        assertThat(series.lessons()).isEmpty();
        assertThat(series.version()).isZero();
    }

    @Test
    void create_withSlug_keepsAValidSlugAndRefusesAnInvalidOne() {
        assertThat(Series.create(UUID.randomUUID(), "my-series-2", "T", "", SeriesStatus.ONGOING, T0)
                        .slug())
                .isEqualTo("my-series-2");
        for (var bad : List.of("My-Series", "a--b", "-a", "a-", "a_b", "a".repeat(81))) {
            assertThatThrownBy(() -> Series.create(UUID.randomUUID(), bad, "T", "", SeriesStatus.ONGOING, T0))
                    .as(bad)
                    .isInstanceOf(SeriesRejectedException.class);
        }
        assertThat(Series.checkedSlug("a".repeat(80))).hasSize(80);
    }

    @Test
    void slugOf_longOrSymbolOnlyTitle_isCutTo80OrRefused() {
        var slug = Series.slugOf("word ".repeat(22));

        assertThat(slug).hasSizeLessThanOrEqualTo(80).doesNotEndWith("-").startsWith("word-word");
        assertThatThrownBy(() -> Series.slugOf("!!! ???")).isInstanceOf(SeriesRejectedException.class);
    }

    @Test
    void create_blankOrLongTitleOrLongDescription_isRefused() {
        assertThatThrownBy(() -> Series.create(UUID.randomUUID(), "s", "   ", "", SeriesStatus.ONGOING, T0))
                .isInstanceOf(SeriesRejectedException.class);
        assertThatThrownBy(() -> Series.create(UUID.randomUUID(), "s", null, "", SeriesStatus.ONGOING, T0))
                .isInstanceOf(SeriesRejectedException.class);
        assertThatThrownBy(() -> Series.create(UUID.randomUUID(), "s", "x".repeat(121), "", SeriesStatus.ONGOING, T0))
                .isInstanceOf(SeriesRejectedException.class);
        assertThatThrownBy(() -> Series.create(UUID.randomUUID(), "s", "T", "x".repeat(501), SeriesStatus.ONGOING, T0))
                .isInstanceOf(SeriesRejectedException.class);
        assertThat(Series.create(UUID.randomUUID(), "s", "x".repeat(120), "x".repeat(500), SeriesStatus.ONGOING, T0)
                        .description())
                .hasSize(500);
        assertThat(Series.create(UUID.randomUUID(), "s", "T", null, SeriesStatus.ONGOING, T0)
                        .description())
                .isEmpty();
    }

    @Test
    void status_ofValue_readsBothAndRefusesOthers() {
        assertThat(SeriesStatus.of("ongoing")).isEqualTo(SeriesStatus.ONGOING);
        assertThat(SeriesStatus.of("completed")).isEqualTo(SeriesStatus.COMPLETED);
        assertThatThrownBy(() -> SeriesStatus.of("ONGOING")).isInstanceOf(SeriesRejectedException.class);
        assertThatThrownBy(() -> SeriesStatus.of(null)).isInstanceOf(SeriesRejectedException.class);
    }

    @Test
    void edit_changesTitleDescriptionStatusButNeverSlugOrLessons() {
        var series = abc();

        var edited = series.edit("New title", "New text", SeriesStatus.COMPLETED, T1);

        assertThat(edited.slug()).isEqualTo(series.slug());
        assertThat(edited.title()).isEqualTo("New title");
        assertThat(edited.description()).isEqualTo("New text");
        assertThat(edited.status()).isEqualTo(SeriesStatus.COMPLETED);
        assertThat(order(edited)).containsExactly(a, b, c);
        assertThat(edited.updatedAt()).isEqualTo(T1);
        assertThatThrownBy(() -> series.edit("", "x", SeriesStatus.ONGOING, T1))
                .isInstanceOf(SeriesRejectedException.class);
    }

    // --- place: add, reorder, above the count, refused positions

    @Test
    void place_newPost_insertsAtThePositionAndShiftsTheRest() {
        var series = abc().place(d, 2, T1);

        assertThat(order(series)).containsExactly(a, d, b, c);
        assertThat(series.position(d)).isEqualTo(2);
        assertThat(series.position(c)).isEqualTo(4);
        assertThat(series.lessons().get(1).createdAt()).isEqualTo(T1);
    }

    @Test
    void place_positionAboveTheCount_putsItLast() {
        assertThat(order(abc().place(d, 99, T1))).containsExactly(a, b, c, d);
        assertThat(order(abc().place(a, 99, T1))).containsExactly(b, c, a);
        assertThat(order(abc().place(a, 3, T1))).containsExactly(b, c, a);
    }

    @Test
    void place_existingLesson_reordersWithoutGapsAndKeepsItsCreatedAt() {
        var series = abc();

        var up = series.place(c, 1, T1);
        var down = series.place(a, 2, T1);
        var same = series.place(b, 2, T1);

        assertThat(order(up)).containsExactly(c, a, b);
        assertThat(order(down)).containsExactly(b, a, c);
        assertThat(order(same)).containsExactly(a, b, c);
        assertThat(up.lessons().get(0).createdAt()).isEqualTo(T0);
        assertThat(up.lessons()).hasSize(3);
    }

    @Test
    void place_positionBelowOne_isRefused() {
        assertThatThrownBy(() -> abc().place(d, 0, T1)).isInstanceOf(SeriesRejectedException.class);
    }

    // --- remove and move between Series

    @Test
    void remove_lesson_closesTheGap() {
        var series = abc().remove(b, T1);

        assertThat(order(series)).containsExactly(a, c);
        assertThat(series.position(c)).isEqualTo(2);
        assertThat(series.contains(b)).isFalse();
        assertThat(series.position(b)).isZero();
        assertThatThrownBy(() -> series.remove(b, T1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void moveBetweenSeries_removeHereAndPlaceThere_leavesBothWithoutGaps() {
        var source = abc();
        var target = empty().place(d, 1, T0);

        var newSource = source.remove(a, T1);
        var newTarget = target.place(a, 1, T1);

        assertThat(order(newSource)).containsExactly(b, c);
        assertThat(order(newTarget)).containsExactly(a, d);
        assertThat(newSource.position(c)).isEqualTo(2);
    }

    @Test
    void lessons_samePostTwice_isRefused() {
        var lessons = List.of(new Lesson(a, T0), new Lesson(a, T0));

        assertThatThrownBy(() -> new Series(UUID.randomUUID(), "s", "T", "", SeriesStatus.ONGOING, lessons, T0, T0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
