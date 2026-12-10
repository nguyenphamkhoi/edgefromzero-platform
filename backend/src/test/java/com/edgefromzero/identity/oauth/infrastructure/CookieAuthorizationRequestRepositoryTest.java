package com.edgefromzero.identity.oauth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;

class CookieAuthorizationRequestRepositoryTest {

    private static final String NAME = CookieAuthorizationRequestRepository.NAME;

    private final MockEnvironment properties = new MockEnvironment()
            .withProperty("platform.public-url", "http://localhost:5183")
            .withProperty("platform.oauth.fake.enabled", "true")
            .withProperty("local.server.port", "8180");
    private final ConfiguredRegistrations registrations =
            new ConfiguredRegistrations(OAuthSettings.from(properties), properties);
    private final CookieAuthorizationRequestRepository repository =
            new CookieAuthorizationRequestRepository(registrations, false);

    private static MockHttpServletRequest start() {
        var request = new MockHttpServletRequest("GET", "/api/v1/auth/oauth/fake/start");
        request.setServerName("localhost");
        return request;
    }

    private static MockHttpServletRequest comingBack(MockHttpServletResponse saved) {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie(NAME, saved.getCookie(NAME).getValue()));
        return request;
    }

    @Test
    void saveThenLoad_roundTripsStateVerifierAndRegistration() {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/x");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        var original = resolver.resolve(start(), "fake");
        var response = new MockHttpServletResponse();

        repository.saveAuthorizationRequest(original, start(), response);
        var loaded = repository.loadAuthorizationRequest(comingBack(response));

        assertThat(loaded.getState()).isEqualTo(original.getState());
        assertThat(loaded.<String>getAttribute(PkceParameterNames.CODE_VERIFIER))
                .isEqualTo(original.<String>getAttribute(PkceParameterNames.CODE_VERIFIER))
                .isNotBlank();
        assertThat(loaded.<String>getAttribute(OAuth2ParameterNames.REGISTRATION_ID))
                .isEqualTo("fake");
        assertThat(loaded.getRedirectUri()).isEqualTo(original.getRedirectUri());
        assertThat(loaded.getClientId()).isEqualTo(original.getClientId());
        assertThat(response.getHeader("Set-Cookie")).contains("HttpOnly", "SameSite=Lax", "Max-Age=600");
    }

    @Test
    void remove_returnsTheRequestAndExpiresTheCookie() {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/x");
        var saved = new MockHttpServletResponse();
        repository.saveAuthorizationRequest(resolver.resolve(start(), "fake"), start(), saved);
        var response = new MockHttpServletResponse();

        var removed = repository.removeAuthorizationRequest(comingBack(saved), response);

        assertThat(removed).isNotNull();
        assertThat(response.getHeader("Set-Cookie")).contains("Max-Age=0");
    }

    @Test
    void load_garbageOrUnknownRegistration_isNull() {
        for (var value : new String[] {"garbage", "a.b.c", "!!.!!.!!.!!", "dW5rbm93bg.c3RhdGU.."}) {
            var request = new MockHttpServletRequest();
            request.setCookies(new Cookie(NAME, value));
            assertThat(repository.loadAuthorizationRequest(request)).isNull();
        }
        assertThat(repository.loadAuthorizationRequest(new MockHttpServletRequest()))
                .isNull();
    }
}
