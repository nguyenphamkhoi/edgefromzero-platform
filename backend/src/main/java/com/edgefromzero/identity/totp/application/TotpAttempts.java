package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Attempt limits of the second factor (ADR 0008 point 5): 5 per ticket and 10 per account in 15 minutes. Counted before the
 * check, in a call that is not inside a transaction, so a refusal keeps its count (ADR 0006); a success gives it back.
 */
@Service
public class TotpAttempts {

    static final int MAX_PER_TICKET = 5;
    static final int MAX_PER_ACCOUNT = 10;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final AttemptCounters counters;
    private final AttemptCounterReset reset;

    public TotpAttempts(AttemptCounters counters, AttemptCounterReset reset) {
        this.counters = counters;
        this.reset = reset;
    }

    /** Counts one attempt; {@code ticketHash} is null outside the login step. Throws {@code 429} past a limit. */
    public void count(UUID userId, String ticketHash, Instant now) {
        var byAccount = counters.hit(AttemptKeys.totpByAccount(userId), WINDOW, now);
        var byTicket = ticketHash == null ? null : counters.hit(AttemptKeys.totpByTicket(ticketHash), WINDOW, now);
        var wait = Math.max(
                wait(byAccount, MAX_PER_ACCOUNT, now), byTicket == null ? 0 : wait(byTicket, MAX_PER_TICKET, now));
        if (wait > 0) {
            throw new RateLimitedException(wait);
        }
    }

    /** Gives the attempt back after a valid code, so only failures remain counted. */
    public void succeeded(UUID userId, String ticketHash) {
        reset.release(AttemptKeys.totpByAccount(userId));
        if (ticketHash != null) {
            reset.release(AttemptKeys.totpByTicket(ticketHash));
        }
    }

    private static long wait(AttemptState state, int max, Instant now) {
        return state.exceeds(max) ? state.retryAfterSeconds(WINDOW, now) : 0;
    }
}
