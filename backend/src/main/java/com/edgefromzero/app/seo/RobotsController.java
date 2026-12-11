package com.edgefromzero.app.seo;

import com.edgefromzero.admin.facade.SiteProperties;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-11 (ADR 0014): {@code /robots.txt}. While the site runs as the beta ({@code platform.site.beta}, {@code SITE_BETA},
 * plan decision 43) it keeps every crawler out; otherwise it allows the site except the API, the staff area, the journal,
 * the account pages and the draft preview (plan decision 56), and names the sitemap. The text is fixed at start-up. Public
 * (GET, and HEAD through Spring MVC); outside {@code /api/v1}, so it is not in the OpenAPI document.
 */
@Hidden
@RestController
class RobotsController {

    static final MediaType TEXT = MediaType.parseMediaType("text/plain;charset=UTF-8");

    private final String text;

    RobotsController(SiteProperties site, SitemapWriter sitemap) {
        this.text = text(site.beta(), sitemap.sitemapUrl());
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> viewRobots() {
        return ResponseEntity.ok()
                .contentType(TEXT)
                .header(HttpHeaders.CACHE_CONTROL, SitemapController.CACHE)
                .body(text);
    }

    static String text(boolean beta, String sitemapUrl) {
        if (beta) {
            return "User-agent: *\nDisallow: /\n";
        }
        return """
                User-agent: *
                Allow: /
                Disallow: /api/
                Disallow: /admin
                Disallow: /journal
                Disallow: /account
                Disallow: /preview

                Sitemap: %s
                """.formatted(sitemapUrl);
    }
}
