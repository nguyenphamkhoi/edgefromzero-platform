package com.edgefromzero.content.feed.api;

import com.edgefromzero.content.feed.application.ReadRssFeed;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-10: {@code /rss.xml}, the URL feed readers follow on the old site, for every visitor (GET, and HEAD through Spring
 * MVC). Outside {@code /api/v1}, so it is not in the OpenAPI document.
 */
@Hidden
@RestController
class RssFeedController {

    static final MediaType RSS = MediaType.parseMediaType("application/rss+xml;charset=UTF-8");
    static final String CACHE = "public, max-age=600";

    private final ReadRssFeed feed;

    RssFeedController(ReadRssFeed feed) {
        this.feed = feed;
    }

    @GetMapping("/rss.xml")
    ResponseEntity<byte[]> viewRssFeed() {
        return ResponseEntity.ok()
                .contentType(RSS)
                .header(HttpHeaders.CACHE_CONTROL, CACHE)
                .body(feed.viewRssFeed());
    }
}
