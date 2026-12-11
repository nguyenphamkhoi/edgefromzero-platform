package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.admin.facade.SocialLink;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The site data every visitor's page needs (ADM-05): no secret, no personal data.
 *
 * @param banner the Announcement banner, null when none is set
 * @param betaBadge the setting {@code site.betaBadge}: show the Beta badge while {@code beta} is on
 * @param beta {@code platform.site.beta} ({@code SITE_BETA})
 */
public record PublicSiteView(
        String name,
        String tagline,
        String description,
        List<SocialLink> socialLinks,
        @Nullable String banner,
        boolean registrationOpen,
        boolean betaBadge,
        boolean beta) {}
