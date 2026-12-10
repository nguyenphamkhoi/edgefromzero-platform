package com.edgefromzero.identity.deletion.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-13 (plan decision 23): a completed login cancels a scheduled deletion. Every path that is about to start a session
 * for an account that proved who it is (password login, the second-factor step, later the OAuth callback) calls
 * {@link #cancelIfScheduled} first. One conditional {@code UPDATE} decides, so a login and the deletion job racing for
 * the same account have exactly one winner. After the due date, or once the account is {@code DELETED}, the login is
 * refused like any wrong credential.
 */
@Service
public class CancelDeletionOnLogin {

    private final DeletionCancelStore store;
    private final AuditRecorder audit;

    public CancelDeletionOnLogin(DeletionCancelStore store, AuditRecorder audit) {
        this.store = store;
        this.audit = audit;
    }

    /**
     * For a path that issues a second-factor ticket before the login completes: throws {@code INVALID_CREDENTIALS} when
     * the grace period is over or the account is gone, so no ticket is issued for it. Changes nothing.
     */
    @Transactional(readOnly = true)
    public void requireNotPastDue(UUID userId, Instant now) {
        if (store.graceOver(userId, now)) {
            throw new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong.");
        }
    }

    /**
     * Returns true when a scheduled deletion was cancelled, false when there was none. Throws
     * {@code INVALID_CREDENTIALS} when the grace period is over or the account is gone.
     */
    @Transactional
    public boolean cancelIfScheduled(UUID userId, Instant now) {
        var cancelled = store.cancelScheduled(userId, now);
        if (cancelled.isPresent()) {
            audit.record(
                    IdentityModuleConfig.SCHEMA,
                    new AuditEntry(
                            userId,
                            cancelled.get(),
                            DeletionEvents.CANCELLED_AUDIT_ACTION,
                            "user",
                            userId.toString(),
                            null,
                            null,
                            null,
                            now));
            return true;
        }
        if (store.graceOver(userId, now)) {
            throw new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong.");
        }
        return false;
    }
}
