package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.session.application.SessionStarter;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * The second step of a login (IDN-09; IDN-08 ends here too): the MFA ticket of IDN-03 plus a code or a recovery code gives a
 * session with {@code mfa_passed}. The attempts are counted before the check; the ticket is consumed only by a valid code.
 * A banned account (IDN-16) gets the refusal of the password step, {@code INVALID_CREDENTIALS}, after the code check, so
 * nobody without the code learns anything about a ban.
 */
@Service
public class LoginTotp {

    private final OneTimeTokenStore tickets;
    private final TotpAttempts attempts;
    private final CodeChecker checker;
    private final SessionStarter sessions;
    private final Clock clock;
    private final ActiveBans bans;

    public LoginTotp(
            OneTimeTokenStore tickets,
            TotpAttempts attempts,
            CodeChecker checker,
            SessionStarter sessions,
            Clock clock,
            ActiveBans bans) {
        this.tickets = tickets;
        this.attempts = attempts;
        this.checker = checker;
        this.sessions = sessions;
        this.clock = clock;
        this.bans = bans;
    }

    public SessionStarter.Started login(String ticket, String code, String userAgent, String ip) {
        var now = clock.instant();
        var hash = OneTimeToken.hash(ticket);
        var userId = tickets.findUsable(hash, TokenPurpose.MFA_TICKET, now)
                .orElseThrow(() ->
                        new BusinessException(IdentityErrorCode.MFA_TICKET_INVALID, "Sign in again to continue."));
        attempts.count(userId, hash, now);
        if (checker.check(userId, code, now).isEmpty()) {
            throw new BusinessException(IdentityErrorCode.LOGIN_MFA_CODE_INVALID, "That code is not valid.");
        }
        if (bans.isBanned(userId, now)) {
            throw new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong.");
        }
        if (tickets.consume(hash, TokenPurpose.MFA_TICKET, now).isEmpty()) {
            throw new BusinessException(IdentityErrorCode.MFA_TICKET_INVALID, "Sign in again to continue.");
        }
        attempts.succeeded(userId, hash);
        return sessions.start(new SessionStarter.Request(userId, userAgent, ip, true));
    }
}
