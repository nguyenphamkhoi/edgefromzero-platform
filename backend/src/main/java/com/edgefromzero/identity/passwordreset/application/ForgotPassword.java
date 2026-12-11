package com.edgefromzero.identity.passwordreset.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * IDN-06: a Member asks for a reset link. Not transactional itself: the attempt is counted and committed before the
 * work (ADR 0006). An unknown address, a deleted account and an account over the limit get the same answer as a known
 * one: nothing is sent, and one BCrypt check is spent so the time does not give the difference away.
 */
@Service
public class ForgotPassword {

    static final int MAX_PER_WINDOW = 3;
    static final Duration WINDOW = Duration.ofHours(1);
    private static final String TIMING_PASSWORD = "unknown-address-timing-equaliser";

    private final AccountStore accounts;
    private final AttemptCounters counters;
    private final PasswordHasher hasher;
    private final ResetIssuer issuer;
    private final Clock clock;

    public ForgotPassword(
            AccountStore accounts, AttemptCounters counters, PasswordHasher hasher, ResetIssuer issuer, Clock clock) {
        this.accounts = accounts;
        this.counters = counters;
        this.hasher = hasher;
        this.issuer = issuer;
        this.clock = clock;
    }

    public void forgot(String rawEmail) {
        EmailAddress email;
        try {
            email = new EmailAddress(rawEmail);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var account = accounts.findLiveByEmail(email);
        if (account.isEmpty()) {
            hasher.hash(TIMING_PASSWORD);
            return;
        }
        var attempts = counters.hit(AttemptKeys.resetByAccount(account.get().id()), WINDOW, clock.instant());
        if (attempts.exceeds(MAX_PER_WINDOW)) {
            hasher.hash(TIMING_PASSWORD);
            return;
        }
        issuer.issue(account.get().id(), email.value(), account.get().displayName());
    }
}
