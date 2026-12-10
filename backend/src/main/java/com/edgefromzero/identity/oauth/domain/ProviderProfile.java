package com.edgefromzero.identity.oauth.domain;

/**
 * What a provider says about the person who signed in. {@code email} and {@code displayName} may be null;
 * {@code emailVerified} is true only when the provider itself marks the address verified. The address is personal data,
 * so it never reaches a log through {@code toString()}.
 */
public record ProviderProfile(
        OAuthProvider provider, String subject, String email, boolean emailVerified, String displayName) {

    @Override
    public String toString() {
        return "ProviderProfile[provider=" + provider + ", ***]";
    }
}
