package com.edgefromzero.identity.oauth.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The local OAuth provider of ADR 0007: three test identities, an authorization code with PKCE, an access token, all
 * in memory. Exists only with {@code OAUTH_FAKE_ENABLED=true}, and the application refuses to start with it unless
 * {@code APP_PUBLIC_URL} is on localhost, so it never runs where it could hand out accounts to anyone.
 */
@Component
@ConditionalOnProperty(name = "platform.oauth.fake.enabled", havingValue = "true")
public class FakeProvider {

    /** A test identity: what the fake user-info endpoint says. */
    public record Identity(String key, String subject, String email, boolean emailVerified, String name) {}

    public static final List<Identity> IDENTITIES = List.of(
            new Identity("alice", "fake-alice", "alice@fake.test", true, "Alice Fake"),
            new Identity("bob", "fake-bob", "bob@fake.test", true, "Bob Fake"),
            new Identity("eve", "fake-eve", "eve@fake.test", false, "Eve Fake"));

    private static final Duration CODE_LIFETIME = Duration.ofMinutes(2);
    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(5);

    private record Code(Identity identity, String challenge, String redirectUri, Instant expiresAt) {}

    private record Grant(Identity identity, Instant expiresAt) {}

    private final Map<String, Code> codes = new ConcurrentHashMap<>();
    private final Map<String, Grant> tokens = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;
    private final String redirectUri;

    FakeProvider(Clock clock, Environment properties) {
        this.clock = clock;
        this.redirectUri = OAuthSettings.from(properties).callbackUri("fake");
    }

    public String clientId() {
        return ConfiguredRegistrations.FAKE_CLIENT_ID;
    }

    public String clientSecret() {
        return ConfiguredRegistrations.FAKE_CLIENT_SECRET;
    }

    /** The only redirect target the fake provider accepts: this application's own callback. */
    public String redirectUri() {
        return redirectUri;
    }

    public Optional<Identity> identity(String key) {
        return IDENTITIES.stream()
                .filter(identity -> identity.key().equals(key))
                .findFirst();
    }

    /** Issues a single-use code bound to the PKCE challenge and the redirect URI of the request. */
    public String issueCode(Identity identity, String codeChallenge, String redirectUri) {
        var now = clock.instant();
        codes.values().removeIf(code -> code.expiresAt().isBefore(now));
        var value = randomValue();
        codes.put(value, new Code(identity, codeChallenge, redirectUri, now.plus(CODE_LIFETIME)));
        return value;
    }

    /** Redeems a code (once): its redirect URI must match and the verifier must hash to the challenge. */
    public Optional<String> redeem(String code, String codeVerifier, String redirectUri) {
        var issued = code == null ? null : codes.remove(code);
        if (issued == null
                || issued.expiresAt().isBefore(clock.instant())
                || !issued.redirectUri().equals(redirectUri)
                || (issued.challenge() != null && !issued.challenge().equals(challengeOf(codeVerifier)))) {
            return Optional.empty();
        }
        var now = clock.instant();
        tokens.values().removeIf(grant -> grant.expiresAt().isBefore(now));
        var token = randomValue();
        tokens.put(token, new Grant(issued.identity(), now.plus(TOKEN_LIFETIME)));
        return Optional.of(token);
    }

    public long tokenLifetimeSeconds() {
        return TOKEN_LIFETIME.toSeconds();
    }

    public Optional<Identity> identityOfToken(String token) {
        var grant = token == null ? null : tokens.get(token);
        return grant == null || grant.expiresAt().isBefore(clock.instant())
                ? Optional.empty()
                : Optional.of(grant.identity());
    }

    private String randomValue() {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** The S256 challenge of a verifier (RFC 7636). */
    static String challengeOf(String verifier) {
        if (verifier == null) {
            return null;
        }
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
