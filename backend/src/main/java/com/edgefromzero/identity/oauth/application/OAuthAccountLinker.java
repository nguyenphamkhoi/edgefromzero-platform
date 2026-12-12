package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.RegistrationEvents;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.DisplayName;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.Handle;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.emailverification.application.VerificationAccounts;
import com.edgefromzero.identity.oauth.application.OAuthRefusedException.Reason;
import com.edgefromzero.identity.oauth.domain.HandleSuggestion;
import com.edgefromzero.identity.oauth.domain.ProviderProfile;
import com.edgefromzero.identity.role.application.RoleChangeEvents;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-08: finds the account a provider login belongs to, in one transaction. A known (provider, subject) pair is that
 * account; otherwise a provider-verified address equal to a live account's address links to it; otherwise a new account
 * is created (MEMBER, ACTIVE, address verified, no password). An address the provider does not call verified never links
 * and never creates an account: the address is the account's key and must have been proven by someone. While the site
 * setting {@code registration.open} is off (ADM-05), a login that would create an account is refused
 * ({@link Reason#REGISTRATION_CLOSED}); known and linkable accounts sign in as before.
 */
@Service
public class OAuthAccountLinker {

    static final String LINKED = "user.oauth-linked";
    private static final int SEQUENTIAL_HANDLES = 50;
    private static final int RANDOM_HANDLES = 20;

    private final OAuthStore store;
    private final AccountStore accounts;
    private final VerificationAccounts verification;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final SiteSettings siteSettings;
    private final Clock clock;

    public OAuthAccountLinker(
            OAuthStore store,
            AccountStore accounts,
            VerificationAccounts verification,
            OutboxPublisher outbox,
            AuditRecorder audit,
            SiteSettings siteSettings,
            Clock clock) {
        this.store = store;
        this.accounts = accounts;
        this.verification = verification;
        this.outbox = outbox;
        this.audit = audit;
        this.siteSettings = siteSettings;
        this.clock = clock;
    }

    /**
     * Throws {@link OAuthRefusedException} when the sign-in cannot go on, {@link
     * com.edgefromzero.identity.account.application.AccountConflictException} or {@link OAuthConflictException} when a
     * parallel request took the handle, the address or the link first (the caller retries).
     */
    @Transactional
    public UUID resolve(ProviderProfile profile, String ip) {
        var now = clock.instant();
        var known = store.findLinkedAccount(profile.provider(), profile.subject());
        if (known.isPresent()) {
            if (known.get().status() == AccountStatus.DELETED) {
                throw new OAuthRefusedException(Reason.ACCOUNT_DELETED);
            }
            return known.get().id();
        }
        var email = verifiedEmail(profile);
        var existing = store.findLiveByEmail(email);
        if (existing.isPresent()) {
            link(existing.get(), profile, email, now, ip, false);
            return existing.get().id();
        }
        return create(profile, email, now, ip);
    }

    private static EmailAddress verifiedEmail(ProviderProfile profile) {
        if (!profile.emailVerified() || profile.email() == null) {
            throw new OAuthRefusedException(Reason.EMAIL_MISSING_OR_UNVERIFIED);
        }
        try {
            return new EmailAddress(profile.email());
        } catch (RegistrationRejectedException invalid) {
            throw new OAuthRefusedException(Reason.EMAIL_MISSING_OR_UNVERIFIED);
        }
    }

    private void link(
            OAuthStore.AccountRef account,
            ProviderProfile profile,
            EmailAddress email,
            Instant now,
            String ip,
            boolean created) {
        store.insertLink(account.id(), profile.provider(), profile.subject(), email.value(), now);
        if (account.status() == AccountStatus.PENDING_VERIFICATION) {
            // The provider verified the address; whoever registered it with a password never did.
            verification.markVerified(account.id(), AccountStatus.ACTIVE, now);
            store.dropUnprovenClaim(account.id(), now);
            outbox.publish(
                    IdentityModuleConfig.SCHEMA,
                    RoleChangeEvents.USER_CHANGED,
                    1,
                    new RoleChangeEvents.UserChanged(account.id(), List.of("status")));
        }
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        account.id(),
                        account.handle(),
                        LINKED,
                        "user",
                        account.id().toString(),
                        ip,
                        null,
                        Map.of("provider", profile.provider().id(), "created", created),
                        now));
    }

    private UUID create(ProviderProfile profile, EmailAddress email, Instant now, String ip) {
        if (!siteSettings.get(SiteSettingKeys.REGISTRATION_OPEN)) {
            throw new OAuthRefusedException(Reason.REGISTRATION_CLOSED);
        }
        var handle = freeHandle(HandleSuggestion.base(email.value()));
        var account = new Account(
                Ids.newId(),
                email,
                new Handle(handle),
                new DisplayName(HandleSuggestion.displayName(profile.displayName(), handle)),
                AccountStatus.ACTIVE,
                Set.of(Role.MEMBER),
                0,
                now);
        accounts.insert(account, null);
        verification.markVerified(account.id(), AccountStatus.ACTIVE, now);
        outbox.publish(
                IdentityModuleConfig.SCHEMA,
                RegistrationEvents.REGISTERED,
                1,
                new RegistrationEvents.UserRegistered(account.id(), handle));
        link(new OAuthStore.AccountRef(account.id(), handle, AccountStatus.ACTIVE), profile, email, now, ip, true);
        return account.id();
    }

    /** The base, then the base with 2, 3, ... and at last random numbers, until one is valid and free. */
    private String freeHandle(String base) {
        for (var attempt = 0; attempt < SEQUENTIAL_HANDLES; attempt++) {
            var candidate = HandleSuggestion.candidate(base, attempt);
            if (HandleSuggestion.valid(candidate) && !store.handleTaken(candidate)) {
                return candidate;
            }
        }
        for (var attempt = 0; attempt < RANDOM_HANDLES; attempt++) {
            var candidate =
                    HandleSuggestion.candidate(base, ThreadLocalRandom.current().nextInt(1000, 100_000));
            if (HandleSuggestion.valid(candidate) && !store.handleTaken(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No free handle found for a new OAuth account");
    }
}
