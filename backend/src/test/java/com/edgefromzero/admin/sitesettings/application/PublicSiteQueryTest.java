package com.edgefromzero.admin.sitesettings.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.admin.facade.SiteProperties;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SocialLink;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class PublicSiteQueryTest {

    @Test
    void readPublicSite_defaults_haveNoBannerAndOpenRegistration() {
        var site = new PublicSiteQuery(new FakeSiteSettings(), new SiteProperties(true)).readPublicSite();

        assertThat(site).isEqualTo(new PublicSiteView("EdgeFromZero", "", "", List.of(), null, true, true, true));
    }

    @Test
    void readPublicSite_changedSettings_areAnsweredWithTheBetaFlag() {
        var settings = new FakeSiteSettings()
                .set(SiteSettingKeys.SITE_NAME, "Edge")
                .set(SiteSettingKeys.SITE_TAGLINE, "Build an edge")
                .set(SiteSettingKeys.SITE_DESCRIPTION, "Trading systems")
                .set(SiteSettingKeys.SITE_SOCIAL_LINKS, List.of(new SocialLink("X", "https://x.test")))
                .set(SiteSettingKeys.SITE_BANNER, "Maintenance at 10:00")
                .set(SiteSettingKeys.REGISTRATION_OPEN, false)
                .set(SiteSettingKeys.SITE_BETA_BADGE, false);

        var site = new PublicSiteQuery(settings, new SiteProperties(false)).readPublicSite();

        assertThat(site)
                .isEqualTo(new PublicSiteView(
                        "Edge",
                        "Build an edge",
                        "Trading systems",
                        List.of(new SocialLink("X", "https://x.test")),
                        "Maintenance at 10:00",
                        false,
                        false,
                        false));
    }
}
