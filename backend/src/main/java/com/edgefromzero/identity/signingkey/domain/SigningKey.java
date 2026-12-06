package com.edgefromzero.identity.signingkey.domain;

import java.time.Instant;

/**
 * Row of {@code identity.signing_keys}: the public half of a key pair as a JWK document and the name of the PEM file that
 * holds the private half (never the private key itself). {@code retireAfter} is set while the key is {@code RETIRING}.
 */
public record SigningKey(
        String kid,
        SigningKeyStatus status,
        String publicJwk,
        String privateKeyFile,
        Instant activatedAt,
        Instant retireAfter) {}
