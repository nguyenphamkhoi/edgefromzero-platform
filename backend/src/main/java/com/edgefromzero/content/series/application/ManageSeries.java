package com.edgefromzero.content.series.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.post.application.Editor;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.domain.Slugs;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesRejectedException;
import com.edgefromzero.content.series.domain.SeriesStatus;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-04: Authors ({@code POST_WRITE}) keep the Series and their Lessons. A Series belongs to the site, not to one
 * Author; a Post can be placed only by an editor who reaches it (its Author, or a holder of {@code POST_PUBLISH}),
 * else it answers {@code 404} as an unknown Post does. Every change of Lessons locks the Series row (two Series in id
 * order for a move), so positions stay 1…k without gaps. No event, no audit entry (CMS-04 section 4).
 */
@Service
public class ManageSeries {

    public static final int MAX_SIZE = 100;
    /** How many {@code -n} suffixes are tried before a derived Slug's clash is answered as taken. */
    private static final int MAX_SLUG_CANDIDATES = 1000;

    private final SeriesStore series;
    private final PostStore posts;
    private final Clock clock;

    public ManageSeries(SeriesStore series, PostStore posts, Clock clock) {
        this.series = series;
        this.posts = posts;
        this.clock = clock;
    }

    /** Ordered by title; {@code page} from 0, {@code size} 1–100, else {@code 400}. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public SeriesListPage listSeries(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        var items = series.page(page, size).stream()
                .map(row -> new SeriesListItem(
                        row.id(), row.slug(), row.title(), row.status().value(), row.lessonCount()))
                .toList();
        return new SeriesListPage(items, page, size, series.count());
    }

    /**
     * A new Series without Lessons. A given Slug that is taken is {@code 409 SERIES_SLUG_TAKEN}; the title's Slug takes
     * {@code -2}, {@code -3} … on a clash (decision 15).
     */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public SeriesDetail createSeries(Editor editor, SeriesCommand command) {
        var now = clock.instant();
        var givenSlug = command.slug() == null || command.slug().isBlank()
                ? null
                : command.slug().strip();
        var created = rejectedAsInvalid(() -> Series.create(
                Ids.newId(),
                givenSlug,
                command.title(),
                command.description(),
                SeriesStatus.of(command.status()),
                now));
        var slug = givenSlug == null ? freeSlug(created.slug()) : created.slug();
        if (givenSlug != null && series.slugTaken(slug)) {
            throw slugTaken();
        }
        var toInsert = new Series(
                created.id(), slug, created.title(), created.description(), created.status(), List.of(), now, now, 0);
        try {
            series.insert(toInsert, actor(editor));
        } catch (SeriesSlugTakenException taken) {
            throw slugTaken();
        }
        return detail(toInsert);
    }

    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public SeriesDetail viewSeries(UUID id) {
        return detail(series.findById(id).orElseThrow(ManageSeries::seriesNotFound));
    }

    /** New title, description and status; the Slug never changes. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public SeriesDetail editSeries(Editor editor, UUID id, SeriesCommand command) {
        var found = series.lockById(id).orElseThrow(ManageSeries::seriesNotFound);
        var edited = rejectedAsInvalid(() ->
                found.edit(command.title(), command.description(), SeriesStatus.of(command.status()), clock.instant()));
        series.update(edited, actor(editor));
        return detail(edited);
    }

    /** Only a Series without Lessons; else {@code 409 SERIES_NOT_EMPTY}. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public void deleteSeries(UUID id) {
        var found = series.lockById(id).orElseThrow(ManageSeries::seriesNotFound);
        if (!found.lessons().isEmpty()) {
            throw new BusinessException(
                    SeriesErrorCode.SERIES_NOT_EMPTY, "The series has lessons; remove them before deleting it.");
        }
        series.delete(id);
    }

    /**
     * Puts the Post at {@code position} of the Series: adds it, reorders it inside the Series, or moves it from another
     * Series in this one transaction. A position above the count puts it last.
     */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public SeriesDetail placeLesson(Editor editor, UUID id, UUID postId, int position) {
        if (position < 1) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "position must be 1 or more.");
        }
        if (!posts.reachableBy(postId, editor.id(), editor.seesAll())) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found.");
        }
        var now = clock.instant();
        var actor = actor(editor);
        var sourceId = series.seriesOfPost(postId).filter(other -> !other.equals(id));
        var locked = lockInIdOrder(sourceId.isEmpty() ? List.of(id) : List.of(id, sourceId.get()));
        var target = locked.stream()
                .filter(one -> one.id().equals(id))
                .findFirst()
                .orElseThrow(ManageSeries::seriesNotFound);
        try {
            if (sourceId.isPresent()) {
                var source = locked.stream()
                        .filter(one -> one.id().equals(sourceId.get()))
                        .findFirst()
                        .filter(one -> one.contains(postId))
                        .orElseThrow(ManageSeries::inOtherSeries); // moved elsewhere meanwhile
                series.saveLessons(source.remove(postId, now), actor);
            }
            var placed = target.place(postId, position, now);
            series.saveLessons(placed, actor);
            return detail(placed);
        } catch (PostInOtherSeriesException lost) {
            throw inOtherSeries();
        }
    }

    /** Takes the Post out of the Series; the later Lessons close the gap. The Post itself is not touched. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public void removeLesson(Editor editor, UUID id, UUID postId) {
        var found = series.lockById(id).orElseThrow(ManageSeries::seriesNotFound);
        if (!found.contains(postId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "Lesson not found.");
        }
        series.saveLessons(found.remove(postId, clock.instant()), actor(editor));
    }

    private List<Series> lockInIdOrder(List<UUID> ids) {
        var sorted = new ArrayList<>(ids);
        sorted.sort(Comparator.naturalOrder());
        return sorted.stream().map(series::lockById).flatMap(Optional::stream).toList();
    }

    /** The first free candidate of the base Slug: {@code base}, {@code base-2}, {@code base-3} … */
    private String freeSlug(String base) {
        for (int n = 1; n <= MAX_SLUG_CANDIDATES; n++) {
            var candidate = Slugs.candidate(base, n);
            if (!series.slugTaken(candidate)) {
                return candidate;
            }
        }
        throw slugTaken();
    }

    private SeriesDetail detail(Series found) {
        var lessons = found.lessons().isEmpty()
                ? List.<SeriesLessonView>of()
                : series.lessonsOf(found.id()).stream()
                        .map(row -> new SeriesLessonView(
                                row.position(), row.postId(), row.slug(), row.title(), row.status()))
                        .toList();
        return new SeriesDetail(
                found.id(),
                found.slug(),
                found.title(),
                found.description(),
                found.status().value(),
                lessons,
                found.createdAt(),
                found.updatedAt());
    }

    private static <T> T rejectedAsInvalid(Supplier<T> change) {
        try {
            return change.get();
        } catch (SeriesRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private static String actor(Editor editor) {
        return Objects.requireNonNull(editor.id()).toString();
    }

    private static BusinessException seriesNotFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Series not found.");
    }

    private static BusinessException slugTaken() {
        return new BusinessException(SeriesErrorCode.SERIES_SLUG_TAKEN, "Another series has this slug.");
    }

    private static BusinessException inOtherSeries() {
        return new BusinessException(
                SeriesErrorCode.POST_IN_OTHER_SERIES,
                "The post became a lesson of another series meanwhile; reload and try again.");
    }
}
