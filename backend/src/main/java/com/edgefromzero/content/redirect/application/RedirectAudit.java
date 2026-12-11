package com.edgefromzero.content.redirect.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The audit entries of CMS-06 ({@code post.slug-changed}, {@code redirect.created}, {@code redirect.updated},
 * {@code redirect.deleted}) as {@code content.audit.recorded}, in the caller's transaction, with the old and new values.
 */
@Component
public class RedirectAudit {

    public static final String REDIRECT = "redirect";
    public static final String CREATED = "redirect.created";
    public static final String UPDATED = "redirect.updated";
    public static final String DELETED = "redirect.deleted";

    private final AuditRecorder audit;
    private final MemberDirectory members;

    public RedirectAudit(AuditRecorder audit, MemberDirectory members) {
        this.audit = audit;
        this.members = members;
    }

    public void record(
            RedirectActor actor,
            String action,
            String targetType,
            String targetId,
            Map<String, Object> before,
            Map<String, Object> after,
            Instant at) {
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(actor.id(), label(actor), action, targetType, targetId, actor.ip(), before, after, at));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(RedirectActor actor) {
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return member == null ? actor.id().toString() : member.handle();
    }
}
