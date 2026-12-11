package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.post_revisions} (CMS-03). */
public interface PostRevisionStore {

    /** A row of the revision list: no body is read. */
    record Summary(
            int number,
            RevisionReason reason,
            String title,
            Instant createdAt,
            String createdBy,
            boolean hasReviewComment) {}

    /** A Revision in the owner's data export (decision 33): no account id. */
    record ExportedRevision(
            int number,
            RevisionReason reason,
            String title,
            String excerpt,
            String bodyHtml,
            String reviewComment,
            Instant createdAt) {}

    /**
     * Writes the Post's title, Excerpt and body as a new Revision numbered one past the Post's newest, at {@code at};
     * returns its number. Concurrent changes of one Post are serialised by the Post's own conditional update.
     */
    int append(Post post, RevisionReason reason, String actor, Instant at);

    /** Sets the Review comment on the Post's newest {@code SUBMIT} Revision; false when it has none. */
    boolean commentNewestSubmit(UUID postId, String comment, String actor, Instant at);

    /** The Review comment of the Post's newest {@code SUBMIT} Revision, if it has one. */
    Optional<String> newestSubmitComment(UUID postId);

    /** One page of the Post's Revisions, newest first. */
    List<Summary> page(UUID postId, int page, int size);

    long count(UUID postId);

    Optional<PostRevision> find(UUID postId, int number);

    /** The Post's highest Revision number, 0 when it has none. */
    int latestNumber(UUID postId);

    /**
     * The newest Revision other than {@code PREVIEW} written at or before the Post was last live ({@code
     * greatest(published_at, updated_content_at)}); empty for a Post that was never published.
     */
    Optional<PostRevision> lastPublished(UUID postId);

    /** Every Revision of the account's Posts, grouped by Post id, each list oldest first. */
    Map<UUID, List<ExportedRevision>> ofAuthor(UUID userId);
}
