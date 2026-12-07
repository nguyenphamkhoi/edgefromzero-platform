package com.edgefromzero.identity.passwordreset.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.application.RoleChangeEvents;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database part of a password reset and of an accepted invitation, in one transaction: the token is consumed (one
 * conditional {@code UPDATE}, so two parallel requests cannot both win), the credential is stored, a pending account
 * becomes active, every session is revoked, the login counter is cleared and the audit entry is written. An unknown,
 * used or expired token gets {@code TOKEN_INVALID}.
 */
@Service
public class PasswordSetter {

    private final OneTimeTokenStore tokens;
    private final PasswordAccounts accounts;
    private final RefreshTokenStore sessions;
    private final AttemptCounterReset counters;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public PasswordSetter(
            OneTimeTokenStore tokens,
            PasswordAccounts accounts,
            RefreshTokenStore sessions,
            AttemptCounterReset counters,
            OutboxPublisher outbox,
            AuditRecorder audit,
            Clock clock) {
        this.tokens = tokens;
        this.accounts = accounts;
        this.sessions = sessions;
        this.counters = counters;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void complete(TokenPurpose purpose, String rawToken, String passwordHash, String auditAction, String ip) {
        var now = clock.instant();
        var userId = tokens.consume(OneTimeToken.hash(rawToken), purpose, now).orElseThrow(PasswordSetter::invalid);
        var account = accounts.lockLive(userId).orElseThrow(PasswordSetter::invalid); // rolls the token back
        var next = account.status().afterEmailVerified();
        accounts.setPassword(userId, passwordHash, next, now);
        sessions.revokeAllSessions(userId, now);
        counters.clear(AttemptKeys.loginByAccount(account.email()));
        if (next != account.status()) {
            outbox.publish(
                    IdentityModuleConfig.SCHEMA,
                    RoleChangeEvents.USER_CHANGED,
                    1,
                    new RoleChangeEvents.UserChanged(userId, List.of("status")));
        }
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        userId,
                        account.handle(),
                        auditAction,
                        "user",
                        userId.toString(),
                        ip,
                        null,
                        Map.of("status", next.name()),
                        now));
    }

    private static BusinessException invalid() {
        return new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired.");
    }
}
