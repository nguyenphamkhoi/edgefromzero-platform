package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportDecision;
import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportStatus;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code forum.reports}, and the reads of the reported content the Moderation queue shows. */
public interface ReportStore {

    /**
     * Inserts an open Report; false when the reporter already has an open Report on the target (the partial unique index
     * {@code reports_open_uq}; the transaction is then unusable and must end).
     */
    boolean insert(NewReport report);

    /** Marks the Report as the one whose arrival hid its target. */
    void markHidTarget(UUID reportId);

    /** The reporters of the target's open Reports. */
    Set<UUID> openReporters(ReportTargetType targetType, UUID targetId);

    /** How many Reports the member filed at or after {@code since}, and the oldest of them (null when none). */
    Filed filedSince(UUID reporterId, Instant since);

    /** Whether the target has any Report, open or decided. */
    boolean anyFor(ReportTargetType targetType, UUID targetId);

    /**
     * Closes every open Report of the target with one conditional {@code UPDATE … WHERE status = 'OPEN'} and answers the
     * closed rows; empty when none was open (another decision closed them first).
     */
    List<ClosedReport> closeOpen(
            ReportTargetType targetType, UUID targetId, ReportDecision decision, UUID decidedBy, Instant at);

    /**
     * One page of the Moderation queue, oldest first: targets with open Reports (by their first Report) and, FRM-14,
     * Threads and Replies that wait for approval (by their creation); {@code targetType} null for every type.
     */
    List<QueueEntry> queue(@Nullable ReportTargetType targetType, int page, int size);

    /** How many items the queue holds: targets with open Reports and posts that wait for approval. */
    long countQueue(@Nullable ReportTargetType targetType);

    /** The target's open Reports, oldest first. */
    List<OpenReport> openReports(ReportTargetType targetType, UUID targetId);

    /** The reported Thread or Reply, whatever its status, deleted ones included; empty for a Member or an unknown id. */
    Optional<ReportedContent> content(ReportTargetType targetType, UUID targetId);

    /** Every Report the member filed, oldest first, for their data export. */
    List<ExportedReport> filedBy(UUID reporterId);

    /** Deletes the member's open Reports (their account was deleted); decided ones stay. Returns how many. */
    int deleteOpenOf(UUID reporterId);

    /**
     * FRM-13: per author, how many Report decisions upheld Reports on their content (Threads, Replies, or the Member
     * themself); an author without any is absent.
     */
    Map<UUID, Long> upheldAgainst(Set<UUID> authorIds);

    /** A Report to insert, open. */
    record NewReport(
            UUID id,
            ReportTargetType targetType,
            UUID targetId,
            UUID reporterId,
            ReportReason reason,
            @Nullable String text,
            Instant createdAt) {}

    /** How many Reports a member filed in a window, and the oldest of them. */
    record Filed(long count, @Nullable Instant oldest) {}

    /** A Report a decision closed. */
    record ClosedReport(UUID reporterId, boolean hidTarget) {}

    /**
     * A queue item: a target with open Reports ({@code kind} {@code REPORT}) or a post that waits for approval
     * ({@code PENDING_APPROVAL}: no Reports, {@code firstReportedAt} is its creation). For a Thread or a Reply, {@code snippet} is the title or the start of the body text and
     * {@code authorId} its author (null for a system Thread); for a Member both are null. {@code hidden} is true while
     * the Thread or Reply is {@code HIDDEN}.
     */
    record QueueEntry(
            QueueItemKind kind,
            ReportTargetType targetType,
            UUID targetId,
            long reportCount,
            List<ReportReason> reasons,
            Instant firstReportedAt,
            @Nullable String snippet,
            @Nullable UUID authorId,
            boolean hidden) {}

    /** An open Report. */
    record OpenReport(
            UUID id,
            UUID reporterId,
            ReportReason reason,
            @Nullable String text,
            Instant createdAt,
            boolean hidTarget) {}

    /**
     * A reported Thread or Reply. {@code status} is {@code VISIBLE}, {@code HIDDEN} or {@code PENDING_APPROVAL};
     * {@code deleted} is true for a soft-deleted one (its body is then empty for a Reply). {@code title} is the Thread's
     * (the Reply's Thread's for a Reply); {@code replyNumber} is null for a Thread; {@code authorId} null for a system
     * Thread; {@code discussion} true for a Discussion thread. {@code threadVisible} and {@code threadDeleted} describe the
     * Thread (the Reply's Thread for a Reply).
     */
    record ReportedContent(
            UUID threadId,
            long threadNumber,
            String threadSlug,
            String title,
            @Nullable Integer replyNumber,
            String bodyHtml,
            String bodyText,
            @Nullable UUID authorId,
            String status,
            boolean deleted,
            boolean discussion,
            boolean threadVisible,
            boolean threadDeleted,
            Instant createdAt) {}

    /** A Report in the member's data export. */
    record ExportedReport(
            ReportTargetType targetType,
            ReportReason reason,
            @Nullable String text,
            ReportStatus status,
            Instant createdAt) {}
}
