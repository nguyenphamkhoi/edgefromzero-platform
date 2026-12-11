package com.edgefromzero.content.progress.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-14: the signed-in Member marks a Published Post read (at the end of its body or by hand), marks it unread and
 * lists what they have read. The Member is always the token's subject; no method takes another Member's id, so nobody,
 * staff included, reads or changes someone else's rows. Any signed-in account may call these; no audit entry.
 */
@Service
public class MyReadingProgress {

    public static final int MAX_SIZE = 100;
    static final String PUBLISHED = "PUBLISHED";

    private final ReadingProgressStore store;
    private final Clock clock;

    public MyReadingProgress(ReadingProgressStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Idempotent: a Post already marked keeps its first time. A Post that is not Published is {@code 404}. */
    @Transactional
    public void markPostRead(UUID member, UUID postId) {
        if (!store.statusOf(postId).map(PUBLISHED::equals).orElse(false)) {
            throw notFound("Post not found.");
        }
        store.mark(member, postId, clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    /** Idempotent: a Post never marked is fine too. Only an unknown id is {@code 404}. */
    @Transactional
    public void markPostUnread(UUID member, UUID postId) {
        if (store.statusOf(postId).isEmpty()) {
            throw notFound("Post not found.");
        }
        store.unmark(member, postId);
    }

    /**
     * The Member's Published Posts read, newest first; {@code seriesSlug} keeps that Series' Lessons ({@code 404} for an
     * unknown Slug), {@code postId} one Post. {@code page} from 0, {@code size} 1–100.
     */
    @Transactional(readOnly = true)
    public ReadingProgressPage listMyReadingProgress(UUID member, String seriesSlug, UUID postId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        UUID seriesId = null;
        if (seriesSlug != null) {
            seriesId = store.findSeriesId(seriesSlug).orElseThrow(() -> notFound("Series not found."));
        }
        var items = store.pageOf(member, seriesId, postId, page, size);
        return new ReadingProgressPage(items, page, size, store.countOf(member, seriesId, postId));
    }

    private static BusinessException notFound(String message) {
        return new BusinessException(CommonErrorCode.NOT_FOUND, message);
    }
}
