package com.edgefromzero.content.facade;

import java.time.Instant;
import java.util.Collection;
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
