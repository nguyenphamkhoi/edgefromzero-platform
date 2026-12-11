package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes the audit entry {@code user.recovery-code-used} (no code, no hash) when a login spends a recovery code. */
@Service
public class RecoveryCodeAudit {

    static final String ACTION = "user.recovery-code-used";

    private final TotpStore store;
    private final AuditRecorder audit;

    public RecoveryCodeAudit(TotpStore store, AuditRecorder audit) {
        this.store = store;
        this.audit = audit;
    }

    @Transactional
    public void recordUsed(UUID userId, String ip, Instant now) {
        var member = store.findMember(userId).orElse(null);
        if (member == null) {
            return;
        }
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        member.id(),
                        member.handle(),
                        ACTION,
                        "user",
                        member.id().toString(),
                        ip,
                        null,
                        Map.of(
                                "recoveryCodesLeft",
                                store.unusedRecoveryHashes(userId).size()),
                        now));
    }
}
