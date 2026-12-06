package com.edgefromzero.identity.signingkey.application;

import com.edgefromzero.identity.signingkey.domain.SigningKey;
import java.time.Instant;
import java.util.List;

/** Persistence of the signing-key rows (table {@code identity.signing_keys}). */
public interface SigningKeyStore {

    /** Turns the {@code ACTIVE} key, if it is not {@code keepKid}, into {@code RETIRING} until {@code retireAfter}. */
    void demoteActiveExcept(String keepKid, Instant retireAfter);

    /** Inserts the key as {@code ACTIVE}, or makes an existing row of this kid {@code ACTIVE} again. */
    void activate(String kid, String publicJwk, String privateKeyFile, Instant now);

    /** The {@code ACTIVE} and {@code RETIRING} keys: the ones that are published and accepted. */
    List<SigningKey> findPublished();

    /** Turns every {@code RETIRING} key whose {@code retire_after} has passed into {@code RETIRED}; returns how many. */
    int retireDue(Instant now);
}
