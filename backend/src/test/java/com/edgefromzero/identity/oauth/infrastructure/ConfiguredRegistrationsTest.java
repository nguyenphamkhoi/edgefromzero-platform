package com.edgefromzero.identity.oauth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ConfiguredRegistrationsTest {

    private static ConfiguredRegistrations registrations(MockEnvironment properties) {
        return new ConfiguredRegistrations(OAuthSettings.from(properties), properties);
    }

    @Test
    void constructor_fakeEnabledWithPublicUrl_refusesToStart() {
        var properties = new MockEnvironment()
                .withProperty("platform.public-url", "https://beta.edgefromzero.com")
                .withProperty("platform.oauth.fake.enabled", "true");

        assertThatThrownBy(() -> registrations(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OAUTH_FAKE_ENABLED");
    }

    @Test
    void constructor_fakeEnabledOnLocalhost_registersFakeWithPortOfThisApplication() {
        var properties = new MockEnvironment()
                .withProperty("platform.public-url", "http://localhost:5183/")
                .withProperty("platform.oauth.fake.enabled", "true")
                .withProperty("local.server.port", "9999");

        var registrations = registrations(properties);

        assertThat(registrations.configured()).containsExactly(OAuthProvider.FAKE);
        var fake = registrations.findByRegistrationId("fake");
        assertThat(fake.getRedirectUri()).isEqualTo("http://localhost:5183/api/v1/auth/oauth/fake/callback");
        assertThat(fake.getProviderDetails().getTokenUri())
                .isEqualTo("http://localhost:9999/api/v1/auth/oauth/fake/token");
        assertThat(fake.getProviderDetails().getAuthorizationUri())
                .isEqualTo("http://localhost:5183/api/v1/auth/oauth/fake/authorize");
    }

    @Test
    void constructor_clientIdsSet_registersOnlyThoseProviders() {
        var properties = new MockEnvironment()
                .withProperty("platform.public-url", "https://beta.edgefromzero.com")
                .withProperty("platform.oauth.github.client-id", "gh-id")
                .withProperty("platform.oauth.github.client-secret", "gh-value");

        var registrations = registrations(properties);

        assertThat(registrations.configured()).containsExactly(OAuthProvider.GITHUB);
        assertThat(registrations.findByRegistrationId("github").getScopes())
                .containsExactlyInAnyOrder("read:user", "user:email");
        assertThat(registrations.findByRegistrationId("google")).isNull();
    }

    @Test
    void constructor_nothingSet_hasNoProvider() {
        assertThat(registrations(new MockEnvironment()).configured()).isEmpty();
    }
}
