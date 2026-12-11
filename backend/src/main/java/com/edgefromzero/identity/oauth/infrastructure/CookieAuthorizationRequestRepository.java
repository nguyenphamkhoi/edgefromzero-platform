package com.edgefromzero.identity.oauth.infrastructure;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;

/**
 * Keeps the authorization request of a login between the redirect to the provider and the callback, in a short-lived
 * {@code HttpOnly} cookie, because the application holds no server session. Only the four values that cannot be
 * recomputed are stored (registration id, state, PKCE verifier, OIDC nonce); the rest of the request is rebuilt from the
 * client registration, so a tampered cookie can pick its own state but nothing else, and nothing is ever deserialised.
 */
final class CookieAuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String NAME = "efz_oauth";
    static final String PATH = "/api/v1/auth/oauth";
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final String SEPARATOR = ".";

    private final ClientRegistrationRepository registrations;
    private final boolean secure;

    CookieAuthorizationRequestRepository(ClientRegistrationRepository registrations, boolean secure) {
        this.registrations = registrations;
        this.secure = secure;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        var cookie = request.getCookies() == null
                ? null
                : Arrays.stream(request.getCookies())
                        .filter(c -> NAME.equals(c.getName()))
                        .findFirst()
                        .orElse(null);
        return cookie == null ? null : decode(cookie.getValue());
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            expire(response);
            return;
        }
        var registrationId = (String) authorizationRequest.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        var verifier = (String) authorizationRequest.getAttribute(PkceParameterNames.CODE_VERIFIER);
        var nonce = (String) authorizationRequest.getAttribute(OidcParameterNames.NONCE);
        var value = String.join(
                SEPARATOR, part(registrationId), part(authorizationRequest.getState()), part(verifier), part(nonce));
        write(response, value, LIFETIME);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        var loaded = loadAuthorizationRequest(request);
        expire(response);
        return loaded;
    }

    private OAuth2AuthorizationRequest decode(String value) {
        var parts = value.split("\\" + SEPARATOR, -1);
        if (parts.length != 4) {
            return null;
        }
        var registrationId = unpart(parts[0]);
        var state = unpart(parts[1]);
        var registration = registrationId == null ? null : registrations.findByRegistrationId(registrationId);
        if (registration == null || state == null) {
            return null;
        }
        var verifier = unpart(parts[2]);
        var nonce = unpart(parts[3]);
        return OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(registration.getProviderDetails().getAuthorizationUri())
                .clientId(registration.getClientId())
                .redirectUri(registration.getRedirectUri())
                .scopes(registration.getScopes())
                .state(state)
                .attributes(attributes -> {
                    attributes.put(OAuth2ParameterNames.REGISTRATION_ID, registrationId);
                    if (verifier != null) {
                        attributes.put(PkceParameterNames.CODE_VERIFIER, verifier);
                    }
                    if (nonce != null) {
                        attributes.put(OidcParameterNames.NONCE, nonce);
                    }
                })
                .build();
    }

    private static String part(String value) {
        return value == null
                ? ""
                : Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String unpart(String value) {
        if (value.isEmpty()) {
            return null;
        }
        try {
            return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private void expire(HttpServletResponse response) {
        write(response, "", Duration.ZERO);
    }

    private void write(HttpServletResponse response, String value, Duration maxAge) {
        var cookie = ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax") // the callback is a top-level GET from the provider
                .path(PATH)
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
