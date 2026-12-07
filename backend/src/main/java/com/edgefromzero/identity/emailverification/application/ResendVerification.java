package com.edgefromzero.identity.emailverification.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * IDN-02: a Member asks for a new verification link. Not transactional itself: the attempt is counted and committed
 * before the work (ADR 0006). The caller cannot tell an unknown address, a verified account and an account over the
 * limit from a success: nothing is sent and nothing differs, except that an unknown address spends one BCrypt check so
 * the time does not give it away.
 */
@Service
public class ResendVerification {

    static final int MAX_PER_WINDOW = 3;
    static final Duration WINDOW = Duration.ofHours(1);
    private static final String TIMING_PASSWORD = "unknown-address-timing-equaliser";

    private final VerificationAccounts accounts;
    private final AttemptCounters counters;
    private final PasswordHasher hasher;
    private final VerificationReissuer reissuer;
    private final Clock clock;

    public ResendVerification(
            VerificationAccounts accounts,
            AttemptCounters counters,
            PasswordHasher hasher,
            VerificationReissuer reissuer,
            Clock clock) {
        this.accounts = accounts;
        this.counters = counters;
        this.hasher = hasher;
        this.reissuer = reissuer;
        this.clock = clock;
    }

    public void resend(String rawEmail) {
        EmailAddress email;
        try {
            email = new EmailAddress(rawEmail);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var pending = accounts.findPendingByEmail(email);
        if (pending.isEmpty()) {
            hasher.hash(TIMING_PASSWORD);
            return;
        }
        var attempts = counters.hit(
                AttemptKeys.resendVerificationByAccount(pending.get().id()), WINDOW, clock.instant());
        if (attempts.exceeds(MAX_PER_WINDOW)) {
            return;
        }
        reissuer.reissue(pending.get(), email);
    }
}
