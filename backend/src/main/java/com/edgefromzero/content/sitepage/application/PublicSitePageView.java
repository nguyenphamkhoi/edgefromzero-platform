package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.content.sitepage.domain.SitePage;
import java.time.Instant;

/** A Site page for every visitor: the stored sanitized HTML as it is (CMS-18). */
public record PublicSitePageView(String slug, String title, String bodyHtml, Instant updatedAt) {

    static PublicSitePageView of(SitePage page) {
        return new PublicSitePageView(page.slug(), page.title(), page.bodyHtml(), page.updatedAt());
    }
}
