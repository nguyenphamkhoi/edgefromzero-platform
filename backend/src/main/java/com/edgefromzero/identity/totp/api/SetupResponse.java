package com.edgefromzero.identity.totp.api;

/** The new secret in Base32 and its {@code otpauth://} link; shown once. */
public record SetupResponse(String secret, String otpauthUrl) {

    @Override
    public String toString() {
        return "SetupResponse[***]";
    }
}
