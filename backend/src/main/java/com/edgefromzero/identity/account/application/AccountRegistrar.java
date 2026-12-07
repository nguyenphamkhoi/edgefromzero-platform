package com.edgefromzero.identity.account.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.RegistrationEvents.RegistrationRepeated;
import com.edgefromzero.identity.account.application.RegistrationEvents.UserRegistered;
import com.edgefromzero.identity.account.application.RegistrationEvents.VerificationRequested;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database part of a registration, in one transaction: the account, its token and its events, or (an address that
 * already has an account) only the "repeated" event. Called by {@link RegisterAccount}, which counts attempts and hashes
 * the password outside any transaction.
 */
@Service
public class AccountRegistrar {

    public static final Duration VERIFICATION_LIFETIME = Duration.ofHours(24);

    private final AccountStore accounts;
    private final OneTimeTokenStore tokens;
    private final OutboxPublisher outbox;
    private final Clock clock;
    private final String publicUrl;

    public AccountRegistrar(
            AccountStore accounts,
            OneTimeTokenStore tokens,
            OutboxPublisher outbox,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.outbox = outbox;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * Creates the account; when the address is already registered creates nothing and publishes the "repeated" event.
     * Throws {@link AccountConflictException} when a concurrent request took the email or the handle first.
     */
    @Transactional
    public void create(Account account, String passwordHash) {
        var existing = accounts.findLiveByEmail(account.email());
        if (existing.isPresent()) {
            publishRepeated(existing.get(), account.email());
            return;
        }
        accounts.insert(account, passwordHash);
        var now = clock.instant();
        var issued = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, account.id(), null, now, VERIFICATION_LIFETIME);
        tokens.save(issued.token());
        outbox.publish(
                IdentityModuleConfig.SCHEMA,
                RegistrationEvents.REGISTERED,
                1,
                new UserRegistered(account.id(), account.handle().value()));
        outbox.publishSensitive(
                IdentityModuleConfig.SCHEMA,
                RegistrationEvents.VERIFICATION_REQUESTED,
                1,
                new VerificationRequested(
                        account.id(),
                        account.email().value(),
                        account.displayName().value(),
                        RegistrationEvents.verificationLink(publicUrl, issued.raw()),
                        issued.token().expiresAt()));
    }

    /** The race loser's path: the address was taken between the check and the insert. */
    @Transactional
    public void repeated(EmailAddress email) {
        accounts.findLiveByEmail(email).ifPresent(existing -> publishRepeated(existing, email));
    }

    private void publishRepeated(AccountStore.ExistingAccount existing, EmailAddress email) {
        outbox.publishSensitive(
                IdentityModuleConfig.SCHEMA,
                RegistrationEvents.REGISTRATION_REPEATED,
                1,
                new RegistrationRepeated(existing.id(), email.value(), existing.displayName()));
    }
}
