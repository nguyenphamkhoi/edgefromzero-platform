package com.edgefromzero.app.seo;

import io.swagger.v3.oas.annotations.Hidden;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-11 (ADR 0014): {@code /sitemap.xml} from the database and {@code /sitemap-index.xml}, the address the old site
 * submitted to search engines, moved to it for good. Public and read-only (GET, and HEAD through Spring MVC); outside
 * {@code /api/v1}, so it is not in the OpenAPI document. A failure is the generic {@code 500} problem.
 */
@Hidden
@RestController
class SitemapController {

    static final MediaType XML = MediaType.parseMediaType("application/xml;charset=UTF-8");
    static final String CACHE = "public, max-age=600";

    private final SitemapWriter writer;

    SitemapController(SitemapWriter writer) {
        this.writer = writer;
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<byte[]> viewSitemap() {
        return ResponseEntity.ok()
                .contentType(XML)
                .header(HttpHeaders.CACHE_CONTROL, CACHE)
                .body(writer.write());
    }

    /** {@code 301} in every case: it reads nothing. */
    @GetMapping("/sitemap-index.xml")
    ResponseEntity<Void> viewSitemapIndexRedirect() {
        return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY)
                .location(URI.create(writer.sitemapUrl()))
                .build();
    }
}
