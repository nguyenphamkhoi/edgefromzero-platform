package com.edgefromzero.identity.login.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.deletion.application.CancelDeletionOnLogin;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.session.application.SessionStarter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * IDN-03: email and password. Not transactional itself: both attempt counters (per account and per IP) are counted and
 * committed before the check (ADR 0006), the session is started in its own transaction. Every refusal (unknown address,
 * deleted account or one past its deletion grace period (IDN-13), no password, wrong password, active ban (IDN-16)) is the same {@code INVALID_CREDENTIALS} after exactly one BCrypt check,
 * against a dummy hash when there is nothing to compare. A success gives the attempt back, so only failures remain.
 */
@Service
public class Login {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    private static final String DUMMY_PASSWORD = "no-account-timing-equaliser";

    /** The request; the password and the address never reach a log. */
    public record Command(String email, String password, String userAgent, String ip) {

        @Override
        public String toString() {
            return "Command[***]";
        }
    }

    /** The outcome: a started session, or a ticket to present with the second factor (no session, no cookie). */
    public sealed interface Result {}

    public record Authenticated(SessionStarter.Started session) implements Result {}

    public record MfaRequired(String ticket) implements Result {

        @Override
        public String toString() {
            return "MfaRequired[ticket=***]";
        }
    }

    private final LoginAccounts accounts;
    private final AttemptCounters counters;
    private final AttemptCounterReset reset;
    private final PasswordVerifier verifier;
    private final MfaRequirement mfa;
    private final MfaTickets tickets;
    private final SessionStarter sessions;
    private final Clock clock;
    private final ActiveBans bans;
    private final CancelDeletionOnLogin deletions;
    private final String dummyHash;

    public Login(
            LoginAccounts accounts,
            AttemptCounters counters,
            AttemptCounterReset reset,
            PasswordHasher hasher,
            PasswordVerifier verifier,
            MfaRequirement mfa,
            MfaTickets tickets,
            SessionStarter sessions,
            Clock clock,
            ActiveBans bans,
            CancelDeletionOnLogin deletions) {
        this.accounts = accounts;
        this.counters = counters;
        this.reset = reset;
        this.verifier = verifier;
        this.mfa = mfa;
        this.tickets = tickets;
        this.sessions = sessions;
        this.clock = clock;
        this.bans = bans;
        this.deletions = deletions;
        this.dummyHash = hasher.hash(DUMMY_PASSWORD);
    }

    public Result login(Command command) {
        EmailAddress email;
        try {
            email = new EmailAddress(command.email());
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var ip = command.ip() == null ? "unknown" : command.ip();
        var accountKey = AttemptKeys.loginByAccount(email.value());
        var ipKey = AttemptKeys.loginByIp(ip);
        var now = clock.instant();
        var byAccount = counters.hit(accountKey, WINDOW, now);
        var byIp = counters.hit(ipKey, WINDOW, now);
        if (byAccount.exceeds(MAX_FAILURES) || byIp.exceeds(MAX_FAILURES)) {
            throw new RateLimitedException(Math.max(wait(byAccount, now), wait(byIp, now)));
        }

        var account = accounts.findByEmail(email, now);
        var hash = account.map(LoginAccounts.Credentialed::passwordHash).orElse(dummyHash);
        var matches = verifier.matches(command.password(), hash); // the one BCrypt check, whatever the account is
        if (account.isEmpty() || !matches || bans.isBanned(account.get().id(), now)) {
            throw invalid();
        }

        var userId = account.get().id();
        reset.clear(accountKey);
        reset.release(ipKey);
        if (mfa.requiredFor(userId)) {
            return new MfaRequired(tickets.issue(userId, clock.instant()));
        }
        deletions.cancelIfScheduled(userId, clock.instant()); // IDN-13: a completed login cancels a scheduled deletion
        return new Authenticated(sessions.start(new SessionStarter.Request(userId, command.userAgent(), ip, false)));
    }

    private static long wait(AttemptState state, java.time.Instant now) {
        return state.exceeds(MAX_FAILURES) ? state.retryAfterSeconds(WINDOW, now) : 0;
    }

    private static BusinessException invalid() {
        return new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong.");
    }
}
