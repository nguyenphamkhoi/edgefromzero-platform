package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import com.edgefromzero.notification.preference.domain.UnsubscribeTokenSecret;
import java.time.Clock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues an unsubscribe token for one email (ADR 0030 as amended, Phase 2 plan decision 41): the email sender calls it
 * just before the SMTP call, outside any transaction, so the hash is committed in its own short transaction. The raw
 * token is returned once and goes only into that email.
 */
@Component
public class UnsubscribeTokens {

    private final UnsubscribeTokenStore store;
    private final Clock clock;

    public UnsubscribeTokens(UnsubscribeTokenStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Stores a fresh token's hash with {@code scope}; returns the raw token. */
    @Transactional
    public String issue(UnsubscribeScope scope) {
        var secret = UnsubscribeTokenSecret.generate();
        store.insert(secret.hash(), scope, clock.instant());
        return secret.raw();
    }
}
