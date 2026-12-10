package com.edgefromzero.identity.oauth.infrastructure;

import com.edgefromzero.identity.oauth.api.OAuthLoginHandlers;
import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.client.OAuth2LoginConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;

/**
 * IDN-08: the OAuth2 client of ADR 0007. The registrations exist only for the providers whose client id is set (and the
 * fake one when enabled); {@code SecurityConfig} applies {@link #oauthLoginCustomizer} to the one security filter chain.
 */
@Configuration(proxyBeanMethods = false)
class OAuthClientConfig {

    @Bean
    ConfiguredRegistrations clientRegistrationRepository(Environment properties) {
        return new ConfiguredRegistrations(OAuthSettings.from(properties), properties);
    }

    @Bean
    Customizer<OAuth2LoginConfigurer<HttpSecurity>> oauthLoginCustomizer(
            ConfiguredRegistrations registrations, OAuthLoginHandlers handlers, Environment properties) {
        var secure = OAuthSettings.from(properties).publicUrl().startsWith("https://");
        var requests = new CookieAuthorizationRequestRepository(registrations, secure);
        var github = new GithubUserService();
        var standard = new DefaultOAuth2UserService();
        return login -> login.loginPage("/login") // the SPA's page: no generated login page
                .authorizationEndpoint(
                        endpoint -> endpoint.authorizationRequestResolver(new StartPathResolver(registrations))
                                .authorizationRequestRepository(requests))
                .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/v1/auth/oauth/*/callback"))
                .userInfoEndpoint(endpoint -> endpoint.userService(request -> OAuthProvider.GITHUB
                                .id()
                                .equals(request.getClientRegistration().getRegistrationId())
                        ? github.loadUser(request)
                        : standard.loadUser(request)))
                .authorizedClientRepository(new DiscardingAuthorizedClients())
                .successHandler(handlers)
                .failureHandler(handlers);
    }

    /** The application keeps no provider access token: it is used once, during the callback. */
    private static final class DiscardingAuthorizedClients implements OAuth2AuthorizedClientRepository {

        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                String clientRegistrationId, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(
                OAuth2AuthorizedClient authorizedClient,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {
            // discarded
        }

        @Override
        public void removeAuthorizedClient(
                String clientRegistrationId,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {
            // nothing was kept
        }
    }
}
