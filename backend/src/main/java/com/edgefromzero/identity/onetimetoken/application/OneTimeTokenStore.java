package com.edgefromzero.identity.onetimetoken.application;

import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence of single-use tokens (table {@code one_time_tokens}); only the hash is stored. */
public interface OneTimeTokenStore {

    void save(OneTimeToken token);

    /**
     * Consumes the token in one conditional {@code UPDATE} (unused, not expired, right purpose) and returns its account;
     * empty for an unknown, used or expired token alike.
     */
    Optional<UUID> consume(String tokenHash, TokenPurpose purpose, Instant now);

    /** The account of an unused, unexpired token of this purpose, without consuming it (IDN-09 checks the code first). */
    Optional<UUID> findUsable(String tokenHash, TokenPurpose purpose, Instant now);

    /** A consumed token's account and its {@code data} (JSON text, null when the token has none). */
    record Consumed(UUID userId, String dataJson) {}

    /** Like {@link #consume}, and returns the token's {@code data} as well. */
    Optional<Consumed> consumeWithData(String tokenHash, TokenPurpose purpose, Instant now);

    /** Expires the account's unused tokens of this purpose, so an older link stops working. */
    void expireUnused(UUID userId, TokenPurpose purpose, Instant now);

    /** Whether the account holds an unused, unexpired token of this purpose. */
    boolean hasUsable(UUID userId, TokenPurpose purpose, Instant now);
}
