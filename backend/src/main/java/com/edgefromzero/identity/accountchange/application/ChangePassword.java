package com.edgefromzero.identity.accountchange.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-07: the signed-in member changes the password with the current one. Not transactional itself: the policy, the
 * attempt count, the BCrypt checks and the new hash come first, outside any transaction; {@link Writer} then stores the
 * hash, revokes every other session and writes the audit entry in one short transaction.
 */
@Service
public class ChangePassword {

    private final PasswordPolicy policy;
    private final CurrentPasswordGate gate;
    private final PasswordHasher hasher;
    private final Writer writer;

    public ChangePassword(PasswordPolicy policy, CurrentPasswordGate gate, PasswordHasher hasher, Writer writer) {
        this.policy = policy;
        this.gate = gate;
        this.hasher = hasher;
        this.writer = writer;
    }

    /** {@code sessionId} is the token's {@code sid}: the session that stays signed in. */
    public void change(UUID userId, UUID sessionId, String currentPassword, String newPassword, String ip) {
        try {
            policy.check(newPassword);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(IdentityErrorCode.of(rejected.problem()), rejected.getMessage());
        }
        var subject = gate.check(userId, currentPassword);
        writer.apply(subject, sessionId, hasher.hash(newPassword), ip);
    }

    /** The database part, in one transaction. */
    @Service
    public static class Writer {

        private final ChangeAccounts accounts;
        private final RefreshTokenStore sessions;
        private final AuditRecorder audit;
        private final Clock clock;

        public Writer(ChangeAccounts accounts, RefreshTokenStore sessions, AuditRecorder audit, Clock clock) {
            this.accounts = accounts;
            this.sessions = sessions;
            this.audit = audit;
            this.clock = clock;
        }

        @Transactional
        public void apply(ChangeAccounts.Subject subject, UUID keepSessionId, String passwordHash, String ip) {
            var now = clock.instant();
            accounts.replacePasswordHash(subject.id(), passwordHash, now);
            var revoked = sessions.revokeOtherSessions(subject.id(), keepSessionId, now);
            audit.record(
                    IdentityModuleConfig.SCHEMA,
                    new AuditEntry(
                            subject.id(),
                            subject.handle(),
                            AccountChangeEvents.PASSWORD_AUDIT_ACTION,
                            "user",
                            subject.id().toString(),
                            ip,
                            null,
                            Map.of("revokedSessions", revoked),
                            now));
        }
    }
}
