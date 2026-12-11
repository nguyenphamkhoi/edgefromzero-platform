package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of the OAuth links (table {@code oauth_links}) and the few account reads the linker needs. */
public interface OAuthStore {

    /** An account (id, handle, status) found through a link or its address. */
    record AccountRef(UUID id, String handle, AccountStatus status) {}

    /** One linked login of a member. */
    record Link(OAuthProvider provider, Instant linkedAt) {}

    /** The account of a known ({@code provider}, {@code subject}) pair, whatever its status. */
    Optional<AccountRef> findLinkedAccount(OAuthProvider provider, String subject);

    /** A live (not deleted) account found by its address. */
    Optional<AccountRef> findLiveByEmail(EmailAddress email);

    boolean handleTaken(String handle);

    /** Throws {@link OAuthConflictException} when the pair is already linked (a parallel callback won). */
    void insertLink(UUID userId, OAuthProvider provider, String subject, String emailAtLink, Instant now);

    List<Link> findLinks(UUID userId);

    /** True when the member has a password. */
    boolean hasPassword(UUID userId);

    /** Deletes the member's link to {@code provider}; false when there was none. */
    boolean deleteLink(UUID userId, OAuthProvider provider);

    /**
     * A pending account whose address a provider has just verified: nobody proved the password or the sessions that
     * exist before, so they are removed (the account's owner is the person the provider verified).
     */
    void dropUnprovenClaim(UUID userId, Instant now);

    /** The handle of a live account, for the audit entry. */
    Optional<String> handleOf(UUID userId);
}
