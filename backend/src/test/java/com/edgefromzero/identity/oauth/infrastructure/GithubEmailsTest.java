package com.edgefromzero.identity.oauth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GithubEmailsTest {

    @Test
    void primaryVerified_primaryAndVerifiedEntry_isChosen() {
        var emails = List.<Map<String, Object>>of(
                Map.of("email", "old@example.com", "primary", false, "verified", true),
                Map.of("email", "main@example.com", "primary", true, "verified", true));

        assertThat(GithubEmails.primaryVerified(emails)).contains("main@example.com");
    }

    @Test
    void primaryVerified_primaryButUnverified_isNotChosen() {
        var emails = List.<Map<String, Object>>of(
                Map.of("email", "main@example.com", "primary", true, "verified", false),
                Map.of("email", "other@example.com", "primary", false, "verified", true));

        assertThat(GithubEmails.primaryVerified(emails)).isEmpty();
    }

    @Test
    void primaryVerified_noAnswer_isEmpty() {
        assertThat(GithubEmails.primaryVerified(null)).isEmpty();
        assertThat(GithubEmails.primaryVerified(List.of())).isEmpty();
    }
}
