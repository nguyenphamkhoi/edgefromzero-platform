package com.edgefromzero.admin.facade;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The deployment's site flags under {@code platform.site} (Phase 2 plan decision 43), a bean any module may inject.
 *
 * @param beta {@code SITE_BETA}: the site runs as the beta ({@code true} unless set, the safe side); the public site data
 *     answers it and robots disallows everything while it is on (CMS-11)
 */
@ConfigurationProperties(prefix = "platform.site")
public record SiteProperties(@DefaultValue("true") boolean beta) {}
