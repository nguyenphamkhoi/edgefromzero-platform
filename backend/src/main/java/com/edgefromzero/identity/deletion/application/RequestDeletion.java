package com.edgefromzero.identity.deletion.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.accountchange.application.ChangeAccounts;
import com.edgefromzero.identity.accountchange.application.CurrentPasswordGate;
import com.edgefromzero.identity.role.application.LastAdministratorException;
import com.edgefromzero.identity.role.application.RoleStore;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-13: the signed-in member schedules the deletion of their own account (plan decisions 22 and 23). Not
 * transactional itself: the re-authentication comes first, outside any transaction, because the wrong-password attempt is
 * counted and committed before the check (ADR 0006); {@link Writer} then schedules, revokes every session and writes
 * the event and the audit entry in one short transaction.
 *
 * <p>An account with a password must send it (missing or wrong: {@code CURRENT_PASSWORD_INVALID}, five per 15 minutes
 * through IDN-07's gate). An account without one (OAuth only) needs a session created less than
 * {@code platform.identity.deletion-recent-login} ago, else {@code RECENT_LOGIN_REQUIRED}.
 */
@Service
public class RequestDeletion {

    /** What the request answers. */
    public record Scheduled(Instant deletionDueAt) {}

    private final ChangeAccounts accounts;
    private final CurrentPasswordGate gate;
    private final DeletionStore store;
    private final Writer writer;
    private final Clock clock;
    private final Duration recentLogin;

    public RequestDeletion(
            ChangeAccounts accounts,
            CurrentPasswordGate gate,
            DeletionStore store,
            Writer writer,
            Clock clock,
            @Value("${platform.identity.deletion-recent-login:PT10M}") Duration recentLogin) {
        this.accounts = accounts;
        this.gate = gate;
        this.store = store;
        this.writer = writer;
        this.clock = clock;
        this.recentLogin = recentLogin;
    }

    /** {@code sessionId} is the token's {@code sid}; {@code password} may be null. */
    public Scheduled request(UUID userId, UUID sessionId, String password, String ip) {
        var subject = accounts.findLive(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        if (subject.passwordHash() == null) {
            requireFreshSession(userId, sessionId);
        } else {
            gate.check(userId, password == null ? "" : password);
        }
        return new Scheduled(writer.schedule(userId, ip));
    }

    private void requireFreshSession(UUID userId, UUID sessionId) {
        var created = sessionId == null
                ? null
                : store.liveSessionCreatedAt(userId, sessionId).orElse(null);
        if (created == null || !created.isAfter(clock.instant().minus(recentLogin))) {
            throw new BusinessException(
                    IdentityErrorCode.RECENT_LOGIN_REQUIRED,
                    "Log in again, then delete your account within a few minutes.");
        }
    }

    /** The database part, in one transaction. */
    @Service
    public static class Writer {

        private final DeletionStore store;
        private final RoleStore roles;
        private final RefreshTokenStore sessions;
        private final OutboxPublisher outbox;
        private final AuditRecorder audit;
        private final Clock clock;
        private final Duration grace;
        private final String publicUrl;

        public Writer(
                DeletionStore store,
                RoleStore roles,
                RefreshTokenStore sessions,
                OutboxPublisher outbox,
                AuditRecorder audit,
                Clock clock,
                @Value("${platform.identity.deletion-grace:P7D}") Duration grace,
                @Value("${platform.public-url:http://localhost:5183}") String publicUrl) {
            this.store = store;
            this.roles = roles;
            this.sessions = sessions;
            this.outbox = outbox;
            this.audit = audit;
            this.clock = clock;
            this.grace = grace;
            this.publicUrl = publicUrl;
        }

        /**
         * Schedules the deletion and returns the due date. An account that is already scheduled keeps its date (the
         * request is repeated, for example from a second tab).
         */
        @Transactional
        public Instant schedule(UUID userId, String ip) {
            var now = clock.instant();
            // The administrator rows are locked before the account row, like IDN-10's role change does.
            if (roles.rolesOf(userId).contains(Role.ADMIN)) {
                roles.lockAdministratorRows();
            }
            var account = store.lockLive(userId)
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue."));
            if (account.status() == AccountStatus.DELETION_SCHEDULED) {
                return account.deletionDueAt();
            }
            if (roles.rolesOf(userId).contains(Role.ADMIN) && roles.countLiveAdministrators() <= 1) {
                throw new LastAdministratorException();
            }
            var dueAt = now.plus(grace);
            store.schedule(userId, dueAt, now);
            sessions.revokeAllSessions(userId, now);
            outbox.publishSensitive(
                    IdentityModuleConfig.SCHEMA,
                    DeletionEvents.DELETION_SCHEDULED,
                    1,
                    new DeletionEvents.DeletionScheduled(
                            userId,
                            account.email(),
                            account.displayName(),
                            account.timeZone(),
                            dueAt,
                            DeletionEvents.loginUrl(publicUrl)));
            audit.record(
                    IdentityModuleConfig.SCHEMA,
                    new AuditEntry(
                            userId,
                            account.handle(),
                            DeletionEvents.REQUESTED_AUDIT_ACTION,
                            "user",
                            userId.toString(),
                            ip,
                            null,
                            Map.of("deletionDueAt", dueAt.toString()),
                            now));
            return dueAt;
        }
    }
}
