package com.edgefromzero.identity.onetimetoken;

import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** In-memory token store with the same rules as the conditional UPDATEs of the JDBC adapter. */
public final class FakeOneTimeTokens implements OneTimeTokenStore {

    public final List<OneTimeToken> tokens = new ArrayList<>();

    @Override
    public void save(OneTimeToken token) {
        tokens.add(token);
    }

    @Override
    public Optional<UUID> findUsable(String tokenHash, TokenPurpose purpose, Instant now) {
        return tokens.stream()
                .filter(t -> t.tokenHash().equals(tokenHash) && t.purpose() == purpose && t.isUsableAt(now))
                .map(OneTimeToken::userId)
                .findFirst();
    }

    @Override
    public Optional<UUID> consume(String tokenHash, TokenPurpose purpose, Instant now) {
        for (var i = 0; i < tokens.size(); i++) {
            var t = tokens.get(i);
            if (t.tokenHash().equals(tokenHash) && t.purpose() == purpose && t.isUsableAt(now)) {
                tokens.set(
                        i,
                        new OneTimeToken(
                                t.tokenHash(),
                                t.purpose(),
                                t.userId(),
                                t.dataJson(),
                                t.expiresAt(),
                                now,
                                t.createdAt()));
                return Optional.of(t.userId());
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<Consumed> consumeWithData(String tokenHash, TokenPurpose purpose, Instant now) {
        var data = tokens.stream()
                .filter(t -> t.tokenHash().equals(tokenHash))
                .map(OneTimeToken::dataJson)
                .findFirst()
                .orElse(null);
        return consume(tokenHash, purpose, now).map(userId -> new Consumed(userId, data));
    }

    @Override
    public boolean hasUsable(UUID userId, TokenPurpose purpose, Instant now) {
        return tokens.stream().anyMatch(t -> t.userId().equals(userId) && t.purpose() == purpose && t.isUsableAt(now));
    }

    @Override
    public void expireUnused(UUID userId, TokenPurpose purpose, Instant now) {
        for (var i = 0; i < tokens.size(); i++) {
            var t = tokens.get(i);
            if (t.userId().equals(userId) && t.purpose() == purpose && t.isUsableAt(now)) {
                tokens.set(
                        i,
                        new OneTimeToken(
                                t.tokenHash(), t.purpose(), t.userId(), t.dataJson(), now, t.usedAt(), t.createdAt()));
            }
        }
    }
}
