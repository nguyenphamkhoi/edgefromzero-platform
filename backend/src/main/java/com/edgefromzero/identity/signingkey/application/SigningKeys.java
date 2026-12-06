package com.edgefromzero.identity.signingkey.application;

import com.edgefromzero.identity.signingkey.domain.SigningKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The signing keys of the access tokens (ADR 0005): activates the configured key at start (rotating the previous one to
 * {@code RETIRING}), hands out the active key pair for signing and the published public keys for verifying and for the
 * JWKS, and retires rotated keys.
 */
@Service
public class SigningKeys {

    private static final Logger log = LoggerFactory.getLogger(SigningKeys.class);
    private static final Duration CACHE = Duration.ofSeconds(30);

    private final SigningKeyStore store;
    private final SigningKeySettings settings;
    private final Clock clock;

    private volatile RSAKey activeKey;
    private volatile Published published;

    public SigningKeys(SigningKeyStore store, SigningKeySettings settings, Clock clock) {
        this.store = store;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Loads the key file of the configured kid and makes it the {@code ACTIVE} key. A missing or unreadable file stops the
     * start; only with {@code generateMissing} (local profile) a missing file is generated instead.
     */
    @Transactional
    public void activateConfiguredKey() {
        var kid = settings.activeKid();
        var key = PemKeyFiles.read(settings.dir(), kid).orElseGet(() -> {
            if (!settings.generateMissing()) {
                throw new IllegalStateException("The signing key file "
                        + settings.dir().resolve(PemKeyFiles.fileName(kid)) + " of JWT_ACTIVE_KID '" + kid
                        + "' does not exist. Create it with generate-signing-key " + kid + ".");
            }
            log.info("Generating the development signing key {}", kid);
            return PemKeyFiles.generate(settings.dir(), kid);
        });
        var now = clock.instant();
        store.demoteActiveExcept(kid, now.plus(settings.accessTokenTtl()));
        store.activate(kid, key.toPublicJWK().toJSONString(), PemKeyFiles.fileName(kid), now);
        activeKey = key;
        published = null;
    }

    /** The key pair that signs new tokens. */
    public RSAKey activeKey() {
        var key = activeKey;
        if (key == null) {
            throw new IllegalStateException("No signing key is active yet.");
        }
        return key;
    }

    /** The public keys of the {@code ACTIVE} and {@code RETIRING} rows (what the JWKS shows and the decoder accepts). */
    public JWKSet publishedKeys() {
        var now = clock.instant();
        var cached = published;
        if (cached != null && now.isBefore(cached.loadedAt.plus(CACHE))) {
            return cached.keys;
        }
        var keys = new JWKSet(
                store.findPublished().stream().map(SigningKeys::toJwk).toList());
        published = new Published(keys, now);
        return keys;
    }

    /** Retires the rotated keys whose last token has expired; returns how many. */
    @Transactional
    public int retireExpired() {
        var retired = store.retireDue(clock.instant());
        if (retired > 0) {
            published = null;
        }
        return retired;
    }

    private static JWK toJwk(SigningKey row) {
        try {
            return JWK.parse(row.publicJwk());
        } catch (ParseException e) {
            throw new IllegalStateException("The stored public key '" + row.kid() + "' is not a valid JWK.", e);
        }
    }

    private record Published(JWKSet keys, Instant loadedAt) {}
}
