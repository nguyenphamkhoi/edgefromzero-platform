package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.domain.RolePermissions;
import com.edgefromzero.identity.sanction.application.SanctionEvents.UserBanned;
import com.edgefromzero.identity.sanction.application.SanctionEvents.UserChanged;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import com.edgefromzero.identity.sanction.domain.SanctionRejectedException;
import com.edgefromzero.identity.sanction.domain.SanctionTerms;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-16: an Administrator bans an account, a Moderator mutes one, and either lifts it again. Each call is one
 * transaction: the sanction row, the sessions of a ban, the event and the audit entry commit together. The active
 * sanction is the only source of the ban state ({@code users.status} has no {@code BANNED}).
 */
@Service
public class ManageSanctions {

    private final SanctionStore store;
    private final RefreshTokenStore sessions;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageSanctions(
            SanctionStore store, RefreshTokenStore sessions, OutboxPublisher outbox, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.sessions = sessions;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** Bans for good ({@code until} null) or until a date; revokes every session of the account. */
    @PreAuthorize("hasAuthority('USER_BAN')")
    @Transactional
    public SanctionView ban(UUID actorId, UUID targetId, String reason, Instant until, String ip) {
        var view = impose(SanctionKind.BAN, actorId, targetId, reason, until, ip);
        sessions.revokeAllSessions(targetId, clock.instant());
        outbox.publish(
                IdentityModuleConfig.SCHEMA, SanctionEvents.USER_BANNED, 1, new UserBanned(targetId, view.until()));
        return view;
    }

    @PreAuthorize("hasAuthority('USER_BAN')")
    @Transactional
    public void unban(UUID actorId, UUID targetId, String ip) {
        lift(SanctionKind.BAN, actorId, targetId, ip);
    }

    /** A mute needs an end date, at most one year away. */
    @PreAuthorize("hasAuthority('USER_MUTE')")
    @Transactional
    public SanctionView mute(UUID actorId, UUID targetId, String reason, Instant until, String ip) {
        var view = impose(SanctionKind.MUTE, actorId, targetId, reason, until, ip);
        changed(targetId, "mute");
        return view;
    }

    @PreAuthorize("hasAuthority('USER_MUTE')")
    @Transactional
    public void unmute(UUID actorId, UUID targetId, String ip) {
        lift(SanctionKind.MUTE, actorId, targetId, ip);
    }

    private SanctionView impose(
            SanctionKind kind, UUID actorId, UUID targetId, String rawReason, Instant rawUntil, String ip) {
        var now = clock.instant();
        String reason;
        Instant until;
        try {
            reason = SanctionTerms.reason(rawReason);
            until = SanctionTerms.until(kind, rawUntil, now);
        } catch (SanctionRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var actor = store.findLive(actorId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
        var target = store.findLive(targetId).orElseThrow(ManageSanctions::notFound);
        var actorRoles = store.rolesOf(actorId);
        var targetRoles = store.rolesOf(targetId);
        if (isProtected(kind, actorId.equals(targetId), actorRoles.contains(Role.ADMIN), targetRoles)) {
            throw new BusinessException(
                    SanctionErrorCode.SANCTION_TARGET_PROTECTED, "This account cannot be sanctioned by you.");
        }
        store.liftExpired(targetId, kind, now);
        if (store.findActive(targetId, kind, now).isPresent()) {
            throw already(kind);
        }
        var id = Ids.newId();
        try {
            store.insert(id, targetId, kind, reason, until, actorId, now);
        } catch (SanctionConflictException conflict) {
            throw already(kind);
        }
        audit(
                actor,
                ip,
                kind == SanctionKind.BAN ? SanctionEvents.AUDIT_BANNED : SanctionEvents.AUDIT_MUTED,
                target,
                null,
                details(reason, until),
                now);
        return new SanctionView(id, kind, reason, until, actor.handle(), now);
    }

    private void lift(SanctionKind kind, UUID actorId, UUID targetId, String ip) {
        var now = clock.instant();
        var actor = store.findLive(actorId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
        var target = store.findLive(targetId).orElseThrow(ManageSanctions::notFound);
        var active = store.findActive(targetId, kind, now)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "No active sanction."));
        if (!store.lift(active.id(), actorId, now)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "No active sanction.");
        }
        changed(targetId, kind == SanctionKind.BAN ? "ban" : "mute");
        audit(
                actor,
                ip,
                kind == SanctionKind.BAN ? SanctionEvents.AUDIT_UNBANNED : SanctionEvents.AUDIT_UNMUTED,
                target,
                details(active.reason(), active.until()),
                null,
                now);
    }

    /** Nobody sanctions themselves; an Administrator is never banned; only an Administrator mutes staff. */
    private static boolean isProtected(
            SanctionKind kind, boolean self, boolean actorIsAdmin, java.util.Set<Role> target) {
        if (self) {
            return true;
        }
        return switch (kind) {
            case BAN -> target.contains(Role.ADMIN);
            case MUTE -> RolePermissions.holdsStaffRole(target) && !actorIsAdmin;
        };
    }

    private void changed(UUID targetId, String what) {
        outbox.publish(
                IdentityModuleConfig.SCHEMA, SanctionEvents.USER_CHANGED, 1, new UserChanged(targetId, List.of(what)));
    }

    private void audit(
            SanctionStore.LiveAccount actor,
            String ip,
            String action,
            SanctionStore.LiveAccount target,
            Map<String, Object> before,
            Map<String, Object> after,
            Instant now) {
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(), actor.handle(), action, "user", target.id().toString(), ip, before, after, now));
    }

    private static Map<String, Object> details(String reason, Instant until) {
        var map = new LinkedHashMap<String, Object>();
        map.put("until", until == null ? null : until.toString());
        map.put("reason", reason);
        return map;
    }

    private static BusinessException already(SanctionKind kind) {
        return kind == SanctionKind.BAN
                ? new BusinessException(SanctionErrorCode.ALREADY_BANNED, "This account is already banned.")
                : new BusinessException(SanctionErrorCode.ALREADY_MUTED, "This account is already muted.");
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found.");
    }
}
