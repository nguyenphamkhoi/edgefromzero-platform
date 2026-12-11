package com.edgefromzero.admin.sitesettings.application;

import com.edgefromzero.admin.facade.SiteProperties;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ADM-05: the public site data, from the cached settings and {@code platform.site.beta}. */
@Service
public class PublicSiteQuery {

    private final SiteSettings settings;
    private final SiteProperties properties;

    public PublicSiteQuery(SiteSettings settings, SiteProperties properties) {
        this.settings = settings;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public PublicSiteView readPublicSite() {
        var banner = settings.get(SiteSettingKeys.SITE_BANNER);
        return new PublicSiteView(
                settings.get(SiteSettingKeys.SITE_NAME),
                settings.get(SiteSettingKeys.SITE_TAGLINE),
                settings.get(SiteSettingKeys.SITE_DESCRIPTION),
                settings.get(SiteSettingKeys.SITE_SOCIAL_LINKS),
                banner.isEmpty() ? null : banner,
                settings.get(SiteSettingKeys.REGISTRATION_OPEN),
                settings.get(SiteSettingKeys.SITE_BETA_BADGE),
                properties.beta());
    }
}
