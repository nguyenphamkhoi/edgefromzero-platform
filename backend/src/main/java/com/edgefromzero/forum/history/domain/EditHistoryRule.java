package com.edgefromzero.forum.history.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The rule of the Edit history (FRM-09): an edit of a Thread's first post or of a Reply at most five minutes after the post
 * was created (inclusive) keeps no revision and sets no "edited" marker; a later edit keeps the replaced version as a
 * revision and marks the post edited.
 */
public final class EditHistoryRule {

    /** How long after creation an edit leaves no trace. */
    public static final Duration PERIOD = Duration.ofMinutes(5);

    private EditHistoryRule() {}

    /** True when an edit at {@code now} comes later than {@code createdAt + 5 minutes}. */
    public static boolean keepsRevision(Instant createdAt, Instant now) {
        return now.isAfter(createdAt.plus(PERIOD));
    }
}
