package com.edgefromzero.notification.preference;

import com.edgefromzero.notification.preference.application.UnsubscribeTokenStore;
import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link UnsubscribeTokenStore} for unit tests. */
public class FakeUnsubscribeTokenStore implements UnsubscribeTokenStore {

    public final Map<String, UnsubscribeScope> tokens = new HashMap<>();

    @Override
    public void insert(String tokenHash, UnsubscribeScope scope, Instant now) {
        if (tokens.putIfAbsent(tokenHash, scope) != null) {
            throw new IllegalStateException("duplicate token hash");
        }
    }

    @Override
    public Optional<UnsubscribeScope> find(String tokenHash) {
        return Optional.ofNullable(tokens.get(tokenHash));
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var before = tokens.size();
        tokens.values().removeIf(scope -> userId.equals(scope.userId()));
        return before - tokens.size();
    }
}
