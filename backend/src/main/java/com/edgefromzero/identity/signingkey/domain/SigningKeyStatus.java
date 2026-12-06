package com.edgefromzero.identity.signingkey.domain;

/** Life of a signing key: {@code ACTIVE} signs and verifies, {@code RETIRING} only verifies, {@code RETIRED} is gone. */
public enum SigningKeyStatus {
    ACTIVE,
    RETIRING,
    RETIRED
}
