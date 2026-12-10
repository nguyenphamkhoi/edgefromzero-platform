package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.accountchange.application.ChangeAccounts;
import com.edgefromzero.identity.accountchange.application.CurrentPasswordGate;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The proof IDN-09 asks before a new authenticator is enrolled, like IDN-13 before a deletion: an account with a password
 * sends it (five wrong ones per 15 minutes, through IDN-07's gate); an account without one (OAuth only) needs a session
 * created less than {@code platform.identity.totp-recent-login} ago, else {@code RECENT_LOGIN_REQUIRED}. Not
 * transactional: the wrong-password attempt is counted and committed before the check (ADR 0006).
 */
@Component
public class TotpReauth {

    private final ChangeAccounts accounts;
    private final CurrentPasswordGate gate;
    private final TotpStore store;
    private final Clock clock;
    private final Duration recentLogin;

    public TotpReauth(
            ChangeAccounts accounts,
            CurrentPasswordGate gate,
            TotpStore store,
            Clock clock,
            @Value("${platform.identity.totp-recent-login:PT10M}") Duration recentLogin) {
        this.accounts = accounts;
        this.gate = gate;
        this.store = store;
        this.clock = clock;
        this.recentLogin = recentLogin;
    }

    /** {@code password} may be null; {@code sessionId} is the token's {@code sid}. */
    public void require(UUID userId, UUID sessionId, String password) {
        var subject = accounts.findLive(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        if (subject.passwordHash() != null) {
            gate.check(userId, password == null ? "" : password);
            return;
        }
        var created = sessionId == null
                ? null
                : store.liveSessionCreatedAt(userId, sessionId).orElse(null);
        if (created == null || !created.isAfter(clock.instant().minus(recentLogin))) {
            throw new BusinessException(
                    IdentityErrorCode.RECENT_LOGIN_REQUIRED,
                    "Log in again, then set up two-factor authentication within a few minutes.");
        }
    }
}
