package com.edgefromzero.notification.email.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Runs the allowlist check over every seed file set, without a database: a bad seed fails the build. */
class SeededTemplatesTest {

    @Test
    void loadAll_everyAccountTemplate_existsAndPassesTheCheck() {
        var templates = SeedTemplates.loadAll();

        assertThat(templates).extracting(EmailTemplate::code).containsExactlyElementsOf(SeedTemplates.CODES);
    }

    @Test
    void loadAll_templates_haveNoRemoteImageOrTrackingPixel() {
        for (var template : SeedTemplates.loadAll()) {
            assertThat(template.bodyHtml()).doesNotContain("<img").doesNotContain("<script");
        }
    }

    @Test
    void load_verifyEmail_declaresTheSpecVariables() {
        assertThat(SeedTemplates.load("ACCOUNT_VERIFY_EMAIL").variables())
                .containsExactly("displayName", "link", "expiresInHours");
        assertThat(SeedTemplates.load("ACCOUNT_INVITATION").variables()).containsExactly("link", "expiresInDays");
    }
}
