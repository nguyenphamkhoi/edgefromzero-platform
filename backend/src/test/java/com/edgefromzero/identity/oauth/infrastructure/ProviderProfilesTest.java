package com.edgefromzero.identity.oauth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

class ProviderProfilesTest {

    private static DefaultOAuth2User user(Map<String, Object> attributes, String nameAttribute) {
        return new DefaultOAuth2User(AuthorityUtils.NO_AUTHORITIES, attributes, nameAttribute);
    }

    @Test
    void of_verifiedEmail_carriesSubjectEmailAndName() {
        var profile = ProviderProfiles.of(
                        OAuthProvider.FAKE,
                        user(Map.of("sub", "s1", "email", "a@x.test", "email_verified", true, "name", "Ann"), "sub"))
                .orElseThrow();

        assertThat(profile.subject()).isEqualTo("s1");
        assertThat(profile.email()).isEqualTo("a@x.test");
        assertThat(profile.emailVerified()).isTrue();
        assertThat(profile.displayName()).isEqualTo("Ann");
    }

    @Test
    void of_githubUserWithNumericIdAndNoName_usesIdAndLogin() {
        var profile = ProviderProfiles.of(
                        OAuthProvider.GITHUB,
                        user(Map.of("id", 42, "login", "octo", "email", "o@x.test", "email_verified", true), "id"))
                .orElseThrow();

        assertThat(profile.subject()).isEqualTo("42");
        assertThat(profile.displayName()).isEqualTo("octo");
    }

    @Test
    void of_emailNotMarkedVerified_isUnverified() {
        var profile = ProviderProfiles.of(OAuthProvider.FAKE, user(Map.of("sub", "s1", "email", "a@x.test"), "sub"))
                .orElseThrow();

        assertThat(profile.emailVerified()).isFalse();
    }

    @Test
    void of_verifiedFlagWithoutAddress_isUnverified() {
        var profile = ProviderProfiles.of(OAuthProvider.FAKE, user(Map.of("sub", "s1", "email_verified", true), "sub"))
                .orElseThrow();

        assertThat(profile.email()).isNull();
        assertThat(profile.emailVerified()).isFalse();
    }

    @Test
    void toString_neverShowsTheAddress() {
        var profile = ProviderProfiles.of(
                        OAuthProvider.FAKE, user(Map.of("sub", "s1", "email", "secret@x.test"), "sub"))
                .orElseThrow();

        assertThat(profile.toString()).doesNotContain("secret@x.test");
    }
}
