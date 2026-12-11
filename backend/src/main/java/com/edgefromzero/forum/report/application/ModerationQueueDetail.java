package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Moderation queue item opened: the reported target's content and its open Reports, oldest first. */
public record ModerationQueueDetail(
        QueueItemKind kind,
        ReportTargetType targetType,
        UUID targetId,
        ReportedTarget target,
        List<ReportView> reports) {

    /** Where the reported content stands; {@code GONE} for a deleted account or content that no longer exists. */
    public enum TargetState {
        VISIBLE,
        HIDDEN,
        PENDING_APPROVAL,
        DELETED,
        GONE
    }

    /**
     * The reported content. A Thread or Reply gives its Thread's number, Slug and title, the Reply's number (null for a
     * Thread), the sanitized HTML (null once deleted) and its creation; a Member gives only the author fields. The
     * author's fields are null for a system Thread or a deleted account; {@code authorMutedUntil} is the end of an
     * active Mute.
     */
    public record ReportedTarget(
            TargetState state,
            @Nullable Long threadNumber,
            @Nullable String threadSlug,
            @Nullable Integer replyNumber,
            @Nullable String title,
            @Nullable String bodyHtml,
            @Nullable Instant createdAt,
            @Nullable UUID authorId,
            @Nullable String authorHandle,
            @Nullable String authorDisplayName,
            @Nullable Instant authorMutedUntil) {}

    /**
     * An open Report. {@code text}, {@code reporterId} and {@code reporterHandle} need {@code REPORT_READ} and are null
     * without it ({@code reporterHandle} also once the account is gone); {@code hidTarget} marks the Report whose
     * arrival hid the target.
     */
    public record ReportView(
            UUID id,
            ReportReason reason,
            @Nullable String text,
            @Nullable UUID reporterId,
            @Nullable String reporterHandle,
            Instant createdAt,
            boolean hidTarget) {}
}
