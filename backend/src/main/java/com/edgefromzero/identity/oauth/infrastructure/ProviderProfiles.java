package com.edgefromzero.identity.oauth.infrastructure;

import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import com.edgefromzero.identity.oauth.domain.ProviderProfile;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;

/** Reads the person a provider vouched for out of the authentication Spring Security built from the callback. */
public final class ProviderProfiles {

    private ProviderProfiles() {}

    /** Empty when the provider is unknown or gave no subject. */
    public static Optional<ProviderProfile> of(OAuth2AuthenticationToken authentication) {
        return OAuthProvider.fromId(authentication.getAuthorizedClientRegistrationId())
                .flatMap(provider -> of(provider, authentication.getPrincipal()));
    }

    static Optional<ProviderProfile> of(OAuthProvider provider, OAuth2User user) {
        var subject = user instanceof OidcUser oidc ? oidc.getSubject() : user.getName();
        if (subject == null || subject.isBlank()) {
            return Optional.empty();
        }
        Map<String, Object> attributes = user.getAttributes();
        var email = attributes.get("email") instanceof String text && !text.isBlank() ? text : null;
        var verified = Boolean.TRUE.equals(attributes.get("email_verified"))
                || "true".equals(String.valueOf(attributes.get("email_verified")));
        var name = attributes.get("name") instanceof String text && !text.isBlank()
                ? text
                : attributes.get("login") instanceof String login ? login : null;
        return Optional.of(new ProviderProfile(provider, subject, email, email != null && verified, name));
    }
}
