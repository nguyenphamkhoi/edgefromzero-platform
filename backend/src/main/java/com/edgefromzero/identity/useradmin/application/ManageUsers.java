package com.edgefromzero.identity.useradmin.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.emailverification.application.VerificationAccounts;
import com.edgefromzero.identity.emailverification.application.VerificationReissuer;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.edgefromzero.identity.totp.application.TotpStore;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-01: the actions of an Administrator on an account that no other feature owns: resend the verification email,
 * reset the second factor, revoke every session. Each is one transaction with its audit entry (actor: the
 * Administrator, target: the account).
 */
@Service
public class ManageUsers {

    private final UserAdminStore store;
    private final VerificationReissuer reissuer;
    private final TotpStore totp;
    private final RefreshTokenStore sessions;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageUsers(
            UserAdminStore store,
            VerificationReissuer reissuer,
            TotpStore totp,
            RefreshTokenStore sessions,
            AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.reissuer = reissuer;
        this.totp = totp;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    /** As IDN-02's resend for that account, without the member's hourly limit. */
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional
    public void resendVerification(UUID actorId, UUID targetId, String ip) {
        var actor = actor(actorId);
        var target = target(targetId);
        if (target.emailVerified()) {
            throw new BusinessException(UserAdminErrorCode.ALREADY_VERIFIED, "The email address is already verified.");
        }
        reissuer.reissue(
                new VerificationAccounts.PendingAccount(target.id(), target.displayName()),
                new EmailAddress(target.email()));
        record(actor, UserAdminEvents.AUDIT_VERIFICATION_RESENT, target, null, null, ip);
    }

    /**
     * Deletes the factor and the recovery codes and revokes the account's sessions, so a staff account has to set the
     * factor up again at its next login.
     */
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional
    public void resetTotp(UUID actorId, UUID targetId, String ip) {
        var actor = actor(actorId);
        var target = target(targetId);
        if (!totp.isEnabled(targetId)) {
            throw new BusinessException(IdentityErrorCode.TOTP_NOT_ENABLED, "Two-factor authentication is not on.");
        }
        totp.delete(targetId);
        var revoked = sessions.revokeAllSessions(targetId, clock.instant());
        record(
                actor,
                UserAdminEvents.AUDIT_TOTP_RESET,
                target,
                Map.of("totp", true),
                Map.of("totp", false, "revokedSessions", revoked),
                ip);
    }

    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional
    public void revokeSessions(UUID actorId, UUID targetId, String ip) {
        var actor = actor(actorId);
        var target = target(targetId);
        var revoked = sessions.revokeAllSessions(targetId, clock.instant());
        record(actor, UserAdminEvents.AUDIT_ALL_SESSIONS_REVOKED, target, null, Map.of("revokedSessions", revoked), ip);
    }

    private UserAdminStore.LiveAccount actor(UUID actorId) {
        return store.findLive(actorId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
    }

    private UserAdminStore.LiveAccount target(UUID targetId) {
        return store.findLive(targetId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found."));
    }

    private void record(
            UserAdminStore.LiveAccount actor,
            String action,
            UserAdminStore.LiveAccount target,
            Map<String, Object> before,
            Map<String, Object> after,
            String ip) {
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        actor.handle(),
                        action,
                        "user",
                        target.id().toString(),
                        ip,
                        before,
                        after,
                        clock.instant()));
    }
}
