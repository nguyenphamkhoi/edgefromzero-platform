package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.content.sitepage.domain.SitePage;
import java.time.Instant;

/** One row of the admin list of Site pages (CMS-18). */
public record SitePageListItem(String slug, String title, Instant updatedAt) {

    static SitePageListItem of(SitePage page) {
        return new SitePageListItem(page.slug(), page.title(), page.updatedAt());
    }
}
