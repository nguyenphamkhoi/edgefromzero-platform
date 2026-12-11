package com.edgefromzero.identity.oauth.domain;

import java.util.Arrays;
import java.util.Optional;

/** An outside login provider. {@code FAKE} is the local test provider served by the app itself (ADR 0007). */
public enum OAuthProvider {
    GOOGLE("google", "Google"),
    GITHUB("github", "GitHub"),
    FAKE("fake", "Fake");

    private final String id;
    private final String displayName;

    OAuthProvider(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    /** The registration id, the path segment and the value stored in {@code oauth_links.provider}. */
    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public static Optional<OAuthProvider> fromId(String id) {
        return Arrays.stream(values()).filter(p -> p.id.equals(id)).findFirst();
    }
}
