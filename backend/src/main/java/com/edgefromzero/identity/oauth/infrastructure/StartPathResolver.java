package com.edgefromzero.identity.oauth.infrastructure;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

/**
 * Starts a login at {@code /api/v1/auth/oauth/{registrationId}/start} (Spring's resolver wants the id last) and adds
 * PKCE to every request. An unconfigured provider resolves to nothing, so the request falls through to the 404 answer.
 */
final class StartPathResolver implements OAuth2AuthorizationRequestResolver {

    private static final AntPathRequestMatcher START =
            new AntPathRequestMatcher("/api/v1/auth/oauth/{registrationId}/start", "GET");

    private final ClientRegistrationRepository registrations;
    private final DefaultOAuth2AuthorizationRequestResolver delegate;

    StartPathResolver(ClientRegistrationRepository registrations) {
        this.registrations = registrations;
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/api/v1/auth/oauth");
        this.delegate.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        var match = START.matcher(request);
        return match.isMatch() ? resolve(request, match.getVariables().get("registrationId")) : null;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        // Spring's resolver throws for an unknown id; here that is a plain "no such provider".
        return registrations.findByRegistrationId(clientRegistrationId) == null
                ? null
                : delegate.resolve(request, clientRegistrationId);
    }
}
