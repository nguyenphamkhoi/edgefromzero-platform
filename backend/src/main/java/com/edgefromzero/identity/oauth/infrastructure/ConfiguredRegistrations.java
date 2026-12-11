package com.edgefromzero.identity.oauth.infrastructure;

import com.edgefromzero.identity.oauth.application.OAuthProviders;
import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.env.Environment;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthenticationMethod;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/**
 * The client registrations of the providers whose client id is set, and nothing else (Spring's in-memory repository
 * refuses an empty list; this one may be empty). The {@code fake} registration points its server-to-server calls
 * (token, user info) at this application's own port, read when first needed because a test server's port is known late.
 */
final class ConfiguredRegistrations implements ClientRegistrationRepository, OAuthProviders {

    static final String FAKE_CLIENT_ID = "fake-client";
    static final String FAKE_CLIENT_SECRET = "fake-secret";
    private static final String FAKE_PATH = "/api/v1/auth/oauth/fake";

    private final Map<String, Supplier<ClientRegistration>> registrations = new LinkedHashMap<>();

    ConfiguredRegistrations(OAuthSettings settings, Environment env) {
        settings.requireSafeFakeProvider();
        if (settings.googleConfigured()) {
            var google = CommonOAuth2Provider.GOOGLE
                    .getBuilder(OAuthProvider.GOOGLE.id())
                    .clientId(settings.googleClientId())
                    .clientSecret(settings.googleClientSecret())
                    .redirectUri(settings.callbackUri(OAuthProvider.GOOGLE.id()))
                    .scope("openid", "email", "profile")
                    .build();
            registrations.put(OAuthProvider.GOOGLE.id(), () -> google);
        }
        if (settings.githubConfigured()) {
            var github = CommonOAuth2Provider.GITHUB
                    .getBuilder(OAuthProvider.GITHUB.id())
                    .clientId(settings.githubClientId())
                    .clientSecret(settings.githubClientSecret())
                    .redirectUri(settings.callbackUri(OAuthProvider.GITHUB.id()))
                    .scope("read:user", "user:email")
                    .build();
            registrations.put(OAuthProvider.GITHUB.id(), () -> github);
        }
        if (settings.fakeEnabled()) {
            registrations.put(OAuthProvider.FAKE.id(), () -> fake(settings, env));
        }
    }

    private static ClientRegistration fake(OAuthSettings settings, Environment env) {
        var port = env.getProperty("local.server.port", env.getProperty("server.port", "8080"));
        var internal = "http://localhost:" + port + FAKE_PATH;
        return ClientRegistration.withRegistrationId(OAuthProvider.FAKE.id())
                .clientId(FAKE_CLIENT_ID)
                .clientSecret(FAKE_CLIENT_SECRET)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(settings.callbackUri(OAuthProvider.FAKE.id()))
                .scope("profile", "email")
                .authorizationUri(settings.publicUrl() + FAKE_PATH + "/authorize")
                .tokenUri(internal + "/token")
                .userInfoUri(internal + "/userinfo")
                .userInfoAuthenticationMethod(
                        AuthenticationMethod
                                .FORM) // POST with the token in the body: a Bearer header would reach the JWT filter
                .userNameAttributeName("sub")
                .clientName(OAuthProvider.FAKE.displayName())
                .build();
    }

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        var registration = registrations.get(registrationId);
        return registration == null ? null : registration.get();
    }

    @Override
    public List<OAuthProvider> configured() {
        var providers = new ArrayList<OAuthProvider>();
        registrations.keySet().forEach(id -> OAuthProvider.fromId(id).ifPresent(providers::add));
        return providers;
    }
}
