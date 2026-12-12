package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportDecision;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.util.List;
import java.util.UUID;

/** The events of Reports (ARCHITECTURE 6.4), published through the forum outbox; neither carries a Report's text. */
public final class ReportEvents {

    public static final String CREATED = "forum.report.created";
    public static final String DECIDED = "forum.report.decided";
    public static final int VERSION = 1;

    private ReportEvents() {}

    /** {@code forum.report.created} v1, one per Report; {@code hidden} is true when this Report hid the target. */
    public record ReportCreated(UUID reportId, ReportTargetType targetType, UUID targetId, boolean hidden) {}

    /**
     * {@code forum.report.decided} v1, one per decision: the reporters of the Reports it closed (each once), the outcome,
     * whether a Ban request goes to the Administrators, and the deciding Moderator.
     */
    public record ReportDecided(
            ReportTargetType targetType,
            UUID targetId,
            ReportDecision.Outcome decision,
            boolean banRequested,
            List<UUID> reporterIds,
            UUID decidedBy) {}
}
