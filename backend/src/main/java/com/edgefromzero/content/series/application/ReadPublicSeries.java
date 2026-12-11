package com.edgefromzero.content.series.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.PostSeriesNav;
import com.edgefromzero.content.post.application.SeriesNavigation;
import com.edgefromzero.content.post.domain.PostKind;
import com.edgefromzero.content.post.domain.ReadingTime;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-04: every visitor reads a Series by its Slug and, on a Post page, "lesson n of m". Only Published Lessons are read,
 * counted and numbered, so no Draft, Scheduled or Unpublished Post's title or Slug ever leaves here; previous and next
 * skip the others. A Series with no Published Lesson answers with an empty list.
 */
@Service
public class ReadPublicSeries implements SeriesNavigation {

    private final SeriesStore series;

    public ReadPublicSeries(SeriesStore series) {
        this.series = series;
    }

    /** The Series of {@code slug} with its Published Lessons in order; an unknown Slug is {@code 404 NOT_FOUND}. */
    @Transactional(readOnly = true)
    public PublicSeries viewPublicSeries(String slug) {
        var found = series.findBySlug(slug)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Series not found."));
        var rows = series.publishedLessons(found.id());
        var lessons = new ArrayList<PublicLesson>(rows.size());
        for (var row : rows) {
            var kind = PostKind.of(row.kind());
            lessons.add(new PublicLesson(
                    lessons.size() + 1,
                    row.slug(),
                    row.title(),
                    kind == PostKind.GOTCHA && row.errorText() != null ? row.errorText() : row.title(),
                    kind.value(),
                    row.excerpt(),
                    row.publishedAt(),
                    ReadingTime.minutes(row.bodyText())));
        }
        return new PublicSeries(
                found.slug(), found.title(), found.description(), found.status().value(), lessons);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PostSeriesNav> navigationOf(UUID postId) {
        var rows = series.publishedLessonsAround(postId);
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).postId().equals(postId)) {
                var current = rows.get(i);
                var previous = i == 0 ? null : link(rows.get(i - 1));
                var next = i == rows.size() - 1 ? null : link(rows.get(i + 1));
                return Optional.of(new PostSeriesNav(
                        current.seriesSlug(), current.seriesTitle(), i + 1, rows.size(), previous, next));
            }
        }
        return Optional.empty();
    }

    private static PostSeriesNav.LessonLink link(SeriesStore.NavRow row) {
        return new PostSeriesNav.LessonLink(row.slug(), row.title());
    }
}
