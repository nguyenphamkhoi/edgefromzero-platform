package com.edgefromzero.identity.emailverification.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountRegistrar;
import com.edgefromzero.identity.account.application.RegistrationEvents;
import com.edgefromzero.identity.account.application.RegistrationEvents.VerificationRequested;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The database part of a resend, in one transaction: old links expire, a new token and its event are written. */
@Service
public class VerificationReissuer {

    private final OneTimeTokenStore tokens;
    private final OutboxPublisher outbox;
    private final Clock clock;
    private final String publicUrl;

    public VerificationReissuer(
            OneTimeTokenStore tokens,
            OutboxPublisher outbox,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.tokens = tokens;
        this.outbox = outbox;
        this.clock = clock;
        this.publicUrl = publicUrl;
    }

    @Transactional
    public void reissue(VerificationAccounts.PendingAccount account, EmailAddress email) {
        var now = clock.instant();
        tokens.expireUnused(account.id(), TokenPurpose.VERIFY_EMAIL, now);
        var issued = OneTimeToken.issue(
                TokenPurpose.VERIFY_EMAIL, account.id(), null, now, AccountRegistrar.VERIFICATION_LIFETIME);
        tokens.save(issued.token());
        outbox.publishSensitive(
                IdentityModuleConfig.SCHEMA,
                RegistrationEvents.VERIFICATION_REQUESTED,
                1,
                new VerificationRequested(
                        account.id(),
                        email.value(),
                        account.displayName(),
                        RegistrationEvents.verificationLink(publicUrl, issued.raw()),
                        issued.token().expiresAt()));
    }
}
