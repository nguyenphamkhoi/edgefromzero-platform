package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The writes of turning two-factor authentication on and off, each in one transaction with its audit entry. */
@Service
public class TotpChanges {

    static final String ENABLED = "user.totp-enabled";
    static final String DISABLED = "user.totp-disabled";

    private final TotpStore store;
    private final RefreshTokenStore sessions;
    private final AuditRecorder audit;
    private final Clock clock;

    public TotpChanges(TotpStore store, RefreshTokenStore sessions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Confirms the pending factor, stores the recovery-code hashes, lets the current session pass the second factor and
     * ends every other session, so a session that did not turn the factor on cannot keep running beside it.
     */
    @Transactional
    public void enable(TotpStore.Member member, UUID sessionId, long step, List<String> recoveryHashes, String ip) {
        var now = clock.instant();
        if (!store.confirm(member.id(), step, now)) {
            throw new BusinessException(
                    IdentityErrorCode.TOTP_NOT_PENDING, "Two-factor setup is not waiting for a code.");
        }
        store.replaceRecoveryCodes(member.id(), recoveryHashes, now);
        var revoked = 0;
        if (sessionId != null) {
            store.markSessionMfaPassed(sessionId, member.id());
            revoked = sessions.revokeOtherSessions(member.id(), sessionId, now);
        }
        record(member, ENABLED, Map.of("totp", false), Map.of("totp", true, "revokedSessions", revoked), ip);
    }

    @Transactional
    public void disable(TotpStore.Member member, String ip) {
        store.delete(member.id());
        record(member, DISABLED, Map.of("totp", true), Map.of("totp", false), ip);
    }

    private void record(
            TotpStore.Member member, String action, Map<String, Object> before, Map<String, Object> after, String ip) {
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        member.id(),
                        member.handle(),
                        action,
                        "user",
                        member.id().toString(),
                        ip,
                        before,
                        after,
                        clock.instant()));
    }
}
