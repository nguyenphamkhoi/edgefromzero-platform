package com.edgefromzero.content.review.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** ADM-07: the reads of the Review queue over {@code content.posts} and {@code content.post_revisions}; no writes. */
public interface ReviewQueueStore {

    /**
     * A Post in review with its newest {@code SUBMIT} Revision. {@code revisionNumber} is null and {@code submittedAt}
     * the Post's last change for a Post submitted before Revisions existed (CMS-03).
     */
    record QueueRow(
            UUID id,
            String title,
            String kind,
            String excerpt,
            UUID authorId,
            Instant submittedAt,
            Integer revisionNumber,
            boolean republication) {}

    /** The newest {@code SUBMIT} Revision of a Post: its number and when it was written. */
    record Submission(int number, Instant at) {}

    /** One page of the Posts in review, oldest submission first; the bodies are not read. */
    List<QueueRow> page(int page, int size);

    /** The number of Posts in review. */
    long count();

    /** The Post's newest {@code SUBMIT} Revision, if it has one. */
    Optional<Submission> newestSubmission(UUID postId);
}
