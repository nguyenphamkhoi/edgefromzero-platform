package com.edgefromzero.content.facade;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Published Posts for other modules (ARCHITECTURE 6.1; the forum link, digests, the newsletter, Open Graph). Only
 * {@code PUBLISHED} Posts are answered: a Draft, an In review, a Scheduled or an Unpublished Post is unknown here. The
 * record is complete (Phase 2 decision 40): later features add methods, never fields.
 */
public interface PostDirectory {

    /** The Published Posts among {@code ids}, by id, in one query; ids of other Posts are absent from the map. */
    Map<UUID, PublishedPost> findPublishedByIds(Collection<UUID> ids);

    /** The Published Post with {@code slug}, if there is one. */
    Optional<PublishedPost> findPublishedBySlug(String slug);

    /**
     * CMS-06, for the Open Graph route (OPS-12): the final target path {@code /posts/<slug>/} of the Redirect from
     * {@code path} (a Post path, with or without its trailing slash), when that target is a Published Post. Read-only:
     * it counts no hit. Empty for any other path.
     */
    Optional<String> resolveRedirect(String path);

    /**
     * NTF-05, for the digests: the newest {@code limit} Posts published after {@code from} and at or before {@code to},
     * newest first, and how many there are in all. A {@code limit} below 1 is a programming error
     * ({@link IllegalArgumentException}).
     */
    PublishedInPeriod findPublishedBetween(Instant from, Instant to, int limit);

    /** The newest Posts of a period and the count of every Post published in it. */
    record PublishedInPeriod(List<PublishedPost> newest, long total) {

        public PublishedInPeriod {
            newest = List.copyOf(newest);
        }
    }

    /**
     * A Published Post.
     *
     * @param kind {@code article}, {@code show-notes} or {@code gotcha}
     * @param errorText the error text of a {@code gotcha}, else null
     * @param authorId null once the Author's account is deleted
     * @param updatedContentAt the last edit after publication, null when there was none
     */
    record PublishedPost(
            UUID id,
            String slug,
            String title,
            String excerpt,
            String kind,
            @Nullable String errorText,
            @Nullable String coverKey,
            @Nullable String coverAlt,
            @Nullable UUID authorId,
            Instant publishedAt,
            @Nullable Instant updatedContentAt) {}
}
