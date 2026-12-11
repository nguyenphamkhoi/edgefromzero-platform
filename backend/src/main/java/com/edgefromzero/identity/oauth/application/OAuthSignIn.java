package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.deletion.application.CancelDeletionOnLogin;
import com.edgefromzero.identity.login.application.MfaRequirement;
import com.edgefromzero.identity.login.application.MfaTickets;
import com.edgefromzero.identity.oauth.domain.ProviderProfile;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.session.application.SessionStarter;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * IDN-08: a provider vouched for a person. Not transactional itself: the account is resolved by
 * {@link OAuthAccountLinker} (one transaction, retried when a parallel request won a unique constraint), then an
 * account with confirmed TOTP gets an MFA ticket (IDN-09's {@code login/totp} finishes the login) and any other starts a
 * session like a password login does ({@link SessionStarter}).
 */
@Service
public class OAuthSignIn {

    static final int MAX_ATTEMPTS = 3;

    /** The outcome: a started session, or a ticket to present with the second factor (no session, no cookie). */
    public sealed interface Outcome {}

    public record Authenticated(SessionStarter.Started session) implements Outcome {}

    public record MfaRequired(String ticket) implements Outcome {

        @Override
        public String toString() {
            return "MfaRequired[ticket=***]";
        }
    }

    private final OAuthAccountLinker linker;
    private final MfaRequirement mfa;
    private final MfaTickets tickets;
    private final SessionStarter sessions;
    private final Clock clock;
    private final ActiveBans bans;
    private final CancelDeletionOnLogin deletions;

    public OAuthSignIn(
            OAuthAccountLinker linker,
            MfaRequirement mfa,
            MfaTickets tickets,
            SessionStarter sessions,
            Clock clock,
            ActiveBans bans,
            CancelDeletionOnLogin deletions) {
        this.linker = linker;
        this.mfa = mfa;
        this.tickets = tickets;
        this.sessions = sessions;
        this.clock = clock;
        this.bans = bans;
        this.deletions = deletions;
    }

    /**
     * Throws {@link OAuthRefusedException} when the account may not sign in; the caller answers {@code OAUTH_FAILED}. A
     * deleted account is refused by the linker; an actively banned one right after it (IDN-16, before any ticket or session).
     */
    public Outcome signIn(ProviderProfile profile, String userAgent, String ip) {
        var userId = resolve(profile, ip);
        var now = clock.instant();
        if (bans.isBanned(userId, now)) {
            throw new OAuthRefusedException(OAuthRefusedException.Reason.ACCOUNT_BANNED);
        }
        if (mfa.requiredFor(userId)) {
            requireNotPastDue(userId, now);
            return new MfaRequired(tickets.issue(userId, now));
        }
        cancelScheduledDeletion(userId, now);
        return new Authenticated(sessions.start(new SessionStarter.Request(userId, userAgent, ip, false)));
    }

    /**
     * IDN-13: a completed login cancels a scheduled deletion, as {@code Login} does. With a second factor the ticket
     * path leaves that to {@code LoginTotp}, which cancels once the factor is proven, but an account past its due date
     * gets no ticket ({@link #requireNotPastDue}). Such an account is refused like a deleted one.
     */
    private void cancelScheduledDeletion(UUID userId, Instant now) {
        try {
            deletions.cancelIfScheduled(userId, now);
        } catch (BusinessException gone) {
            throw new OAuthRefusedException(OAuthRefusedException.Reason.ACCOUNT_DELETED);
        }
    }

    private void requireNotPastDue(UUID userId, Instant now) {
        try {
            deletions.requireNotPastDue(userId, now);
        } catch (BusinessException gone) {
            throw new OAuthRefusedException(OAuthRefusedException.Reason.ACCOUNT_DELETED);
        }
    }

    private UUID resolve(ProviderProfile profile, String ip) {
        for (var attempt = 1; ; attempt++) {
            try {
                return linker.resolve(profile, ip);
            } catch (AccountConflictException | OAuthConflictException conflict) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw new OAuthRefusedException(OAuthRefusedException.Reason.PROVIDER_ERROR);
                }
            }
        }
    }
}
