package com.edgefromzero.identity.accountchange.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The check both changes of IDN-07 start with: the signed-in member types the current password. Not transactional: the
 * attempt is counted and committed before the check (ADR 0006), so a stolen session cannot guess; 5 wrong passwords per
 * 15 minutes, a right one gives its attempt back. An account without a password (OAuth only) gets
 * {@code PASSWORD_NOT_SET}, an unknown or deleted one {@code UNAUTHENTICATED}.
 */
@Component
public class CurrentPasswordGate {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final ChangeAccounts accounts;
    private final AttemptCounters counters;
    private final AttemptCounterReset reset;
    private final PasswordVerifier verifier;
    private final Clock clock;

    public CurrentPasswordGate(
            ChangeAccounts accounts,
            AttemptCounters counters,
            AttemptCounterReset reset,
            PasswordVerifier verifier,
            Clock clock) {
        this.accounts = accounts;
        this.counters = counters;
        this.reset = reset;
        this.verifier = verifier;
        this.clock = clock;
    }

    /** Counts the attempt, checks the password with one BCrypt comparison and returns the account on success. */
    public ChangeAccounts.Subject check(UUID userId, String currentPassword) {
        var key = AttemptKeys.passwordByAccount(userId);
        var now = clock.instant();
        var attempts = counters.hit(key, WINDOW, now);
        if (attempts.exceeds(MAX_FAILURES)) {
            throw new RateLimitedException(attempts.retryAfterSeconds(WINDOW, now));
        }
        var subject = accounts.findLive(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        if (subject.passwordHash() == null) {
            throw new BusinessException(
                    IdentityErrorCode.PASSWORD_NOT_SET, "This account has no password yet. Use \"Forgot password\".");
        }
        if (!verifier.matches(currentPassword, subject.passwordHash())) {
            throw new BusinessException(IdentityErrorCode.CURRENT_PASSWORD_INVALID, "The current password is wrong.");
        }
        reset.release(key);
        return subject;
    }
}
