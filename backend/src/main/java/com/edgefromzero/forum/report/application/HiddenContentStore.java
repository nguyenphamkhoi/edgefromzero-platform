package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** ADM-04: the reads of hidden Threads and Replies for the Moderation workspace. */
public interface HiddenContentStore {

    /**
     * One page of the Threads and Replies in status {@code HIDDEN} that are not soft-deleted (nor in a soft-deleted
     * Thread), newest hidden first ({@code updated_at} descending); {@code targetType} null for both, {@code q} a text searched
     * case-insensitively (the Thread's title and first post, the Reply's text) or null.
     */
    List<HiddenEntry> hidden(@Nullable ReportTargetType targetType, @Nullable String q, int page, int size);

    /** How many hidden Threads and Replies match. */
    long countHidden(@Nullable ReportTargetType targetType, @Nullable String q);

    /**
     * A hidden Thread or Reply: {@code threadNumber} the Thread's number (the Reply's Thread's), {@code replyNumber} null
     * for a Thread, {@code snippet} the Thread's title or the start of the Reply's text, {@code authorId} null for a system
     * Thread, {@code openReports} its open Reports, {@code hiddenSince} its last change.
     */
    record HiddenEntry(
            ReportTargetType targetType,
            UUID targetId,
            long threadNumber,
            @Nullable Integer replyNumber,
            String snippet,
            @Nullable UUID authorId,
            long openReports,
            Instant hiddenSince) {}
}
