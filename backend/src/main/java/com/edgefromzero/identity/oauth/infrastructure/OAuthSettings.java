package com.edgefromzero.identity.oauth.infrastructure;

import org.springframework.core.env.Environment;

/**
 * The OAuth configuration, read once from {@code platform.oauth.*} (variables {@code OAUTH_GOOGLE_*},
 * {@code OAUTH_GITHUB_*}, {@code OAUTH_FAKE_ENABLED}). A provider is configured when its client id is set.
 */
record OAuthSettings(
        String publicUrl,
        String googleClientId,
        String googleClientSecret,
        String githubClientId,
        String githubClientSecret,
        boolean fakeEnabled) {

    static OAuthSettings from(Environment env) {
        var url = env.getProperty("platform.public-url", "http://localhost:5183");
        return new OAuthSettings(
                url.endsWith("/") ? url.substring(0, url.length() - 1) : url,
                env.getProperty("platform.oauth.google.client-id", ""),
                env.getProperty("platform.oauth.google.client-secret", ""),
                env.getProperty("platform.oauth.github.client-id", ""),
                env.getProperty("platform.oauth.github.client-secret", ""),
                env.getProperty("platform.oauth.fake.enabled", Boolean.class, false));
    }

    boolean googleConfigured() {
        return !googleClientId.isBlank();
    }

    boolean githubConfigured() {
        return !githubClientId.isBlank();
    }

    /** The fake provider hands out identities to anyone: it runs only where the public URL is this machine. */
    void requireSafeFakeProvider() {
        if (fakeEnabled && !publicUrl.startsWith("http://localhost")) {
            throw new IllegalStateException(
                    "OAUTH_FAKE_ENABLED=true is allowed only when APP_PUBLIC_URL starts with http://localhost");
        }
    }

    String callbackUri(String registrationId) {
        return publicUrl + "/api/v1/auth/oauth/" + registrationId + "/callback";
    }
}
