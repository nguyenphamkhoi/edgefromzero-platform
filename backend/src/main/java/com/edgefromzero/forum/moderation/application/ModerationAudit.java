package com.edgefromzero.forum.moderation.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * One audit entry per moderation action, as {@code forum.audit.recorded} through the forum outbox in the caller's
 * transaction: the actor's handle (through the identity facade) or {@code system}, the target and the changed field.
 */
@Component
class ModerationAudit {

    static final String THREAD = "thread";
    static final String REPLY = "reply";

    private final AuditRecorder audit;
    private final MemberDirectory members;

    ModerationAudit(AuditRecorder audit, MemberDirectory members) {
        this.audit = audit;
        this.members = members;
    }

    void record(
            ModerationActor actor,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> before,
            Map<String, Object> after,
            Instant at) {
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor),
                        action,
                        targetType,
                        targetId.toString(),
                        actor.ip(),
                        before,
                        after,
                        at));
    }

    /** The actor's handle; {@code system} for the system, the account id when the account is gone. */
    private String label(ModerationActor actor) {
        if (actor.isSystem()) {
            return ModerationActor.SYSTEM;
        }
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return member == null ? actor.id().toString() : member.handle();
    }
}
