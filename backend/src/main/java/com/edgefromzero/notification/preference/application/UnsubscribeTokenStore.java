package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** SQL of {@code notification.unsubscribe_tokens} (NTF-04, ADR 0030); every method runs in the caller's transaction. */
public interface UnsubscribeTokenStore {

    void insert(String tokenHash, UnsubscribeScope scope, Instant now);

    Optional<UnsubscribeScope> find(String tokenHash);

    /** Deletes every token of the Member (the account was deleted); returns how many. */
    int deleteOfUser(UUID userId);
}
