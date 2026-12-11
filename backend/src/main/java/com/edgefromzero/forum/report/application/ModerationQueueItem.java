package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One row of the Moderation queue: a target with open Reports ({@code kind REPORT}) or, FRM-14, a Thread or Reply that
 * waits for approval ({@code kind PENDING_APPROVAL}: {@code reportCount} 0, no reasons, {@code firstReportedAt} is the
 * post's creation). {@code snippet} is a Thread's title, the start of a
 * Reply's text (empty once deleted) or a Member's display name (empty once the account is gone); {@code authorHandle}
 * the author's (or the Member's) handle, null for a system Thread or a deleted account; {@code reasons} the distinct
 * reasons; {@code hidden} true while the Thread or Reply is hidden.
 */
public record ModerationQueueItem(
        QueueItemKind kind,
        ReportTargetType targetType,
        UUID targetId,
        String snippet,
        @Nullable String authorHandle,
        long reportCount,
        List<ReportReason> reasons,
        boolean hidden,
        Instant firstReportedAt) {}
