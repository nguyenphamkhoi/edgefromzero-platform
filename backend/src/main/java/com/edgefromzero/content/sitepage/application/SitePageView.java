package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.content.sitepage.domain.SitePage;
import java.time.Instant;

/** A Site page for its editor, with the {@code version} a save sends back (CMS-18). */
public record SitePageView(String slug, String title, String bodyHtml, long version, Instant updatedAt) {

    static SitePageView of(SitePage page) {
        return new SitePageView(page.slug(), page.title(), page.bodyHtml(), page.version(), page.updatedAt());
    }
}
