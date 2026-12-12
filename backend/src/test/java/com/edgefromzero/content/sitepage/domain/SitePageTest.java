package com.edgefromzero.content.sitepage.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SitePageTest {

    private static final Instant READ = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final SitePage page = new SitePage(UUID.randomUUID(), "about", "About", "<p>Old</p>", 3, READ);

    @Test
    void rewrite_validTitle_keepsSlugAndVersionAndTakesTitleBodyAndTime() {
        var changed = page.rewrite("  About us  ", "<p>New</p>", NOW);

        assertThat(changed.slug()).isEqualTo("about");
        assertThat(changed.title()).isEqualTo("About us");
        assertThat(changed.bodyHtml()).isEqualTo("<p>New</p>");
        assertThat(changed.version()).isEqualTo(3);
        assertThat(changed.updatedAt()).isEqualTo(NOW);
        assertThat(changed.id()).isEqualTo(page.id());
    }

    @Test
    void rewrite_blankOrMissingTitle_isRejected() {
        assertThatThrownBy(() -> page.rewrite("   ", "<p>x</p>", NOW)).isInstanceOf(SitePageRejectedException.class);
        assertThatThrownBy(() -> page.rewrite(null, "<p>x</p>", NOW)).isInstanceOf(SitePageRejectedException.class);
    }

    @Test
    void rewrite_titleOfHundredCharacters_isAcceptedAndOneMoreIsRejected() {
        assertThat(page.rewrite("a".repeat(100), "", NOW).title()).hasSize(100);
        assertThatThrownBy(() -> page.rewrite("a".repeat(101), "", NOW))
                .isInstanceOf(SitePageRejectedException.class)
                .hasMessageContaining("100");
    }
}
