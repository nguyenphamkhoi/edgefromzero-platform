package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The audit entry {@code report.decided} as {@code forum.audit.recorded} through the forum outbox, in the decision's
 * transaction: the Moderator's handle, the decided target ({@code thread}, {@code reply} or {@code user}) and
 * {@code after {decision, banRequested, closedReports}}; no Report text.
 */
@Component
class ReportAudit {

    static final String DECIDED = "report.decided";

    private final AuditRecorder audit;
    private final MemberDirectory members;

    ReportAudit(AuditRecorder audit, MemberDirectory members) {
        this.audit = audit;
        this.members = members;
    }

    void decided(
            ModerationActor actor, ReportTargetType targetType, UUID targetId, Map<String, Object> after, Instant at) {
        var member = members.find(Set.of(actor.id())).get(actor.id());
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        member == null ? actor.id().toString() : member.handle(),
                        DECIDED,
                        auditType(targetType),
                        targetId.toString(),
                        actor.ip(),
                        null,
                        after,
                        at));
    }

    /** The audit log's name of the target: {@code thread}, {@code reply}, or {@code user} for a Member. */
    static String auditType(ReportTargetType targetType) {
        return switch (targetType) {
            case THREAD -> "thread";
            case REPLY -> "reply";
            case MEMBER -> "user";
        };
    }
}
