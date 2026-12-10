package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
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
    private final AuditRecorder audit;
    private final Clock clock;

    public TotpChanges(TotpStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    /** Confirms the pending factor, stores the recovery-code hashes and lets the current session pass the second factor. */
    @Transactional
    public void enable(TotpStore.Member member, UUID sessionId, long step, List<String> recoveryHashes, String ip) {
        var now = clock.instant();
        if (!store.confirm(member.id(), step, now)) {
            throw new BusinessException(
                    IdentityErrorCode.TOTP_NOT_PENDING, "Two-factor setup is not waiting for a code.");
        }
        store.replaceRecoveryCodes(member.id(), recoveryHashes, now);
        if (sessionId != null) {
            store.markSessionMfaPassed(sessionId, member.id());
        }
        record(member, ENABLED, Map.of("totp", false), Map.of("totp", true), ip);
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
