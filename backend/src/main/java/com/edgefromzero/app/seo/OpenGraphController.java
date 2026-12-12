package com.edgefromzero.app.seo;

import com.edgefromzero.app.seo.PreviewPages.FixedPage;
import com.edgefromzero.app.seo.PreviewPages.Moved;
import com.edgefromzero.app.seo.PreviewPages.Page;
import com.edgefromzero.app.seo.PreviewPages.Preview;
import com.edgefromzero.app.seo.PreviewPages.Unavailable;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * OPS-12 (ADR 0013 as amended): the SPA's {@code index.html} with the Open Graph tags of a Post or a Thread, for the HTML
 * requests Caddy sends here (GET, and HEAD through Spring MVC); public and read-only. Answers are HTML, never RFC 7807
 * problems: {@code 200} with the tags, {@code 404} with the unchanged shell, {@code 301} to the canonical path,
 * {@code 503} without a template; always {@code Cache-Control: no-cache}. Outside {@code /api/v1}, so it is not in the
 * OpenAPI document.
 *
 * <p>MIG-03 (ADR 0034): also every list and site page of the old sitemap. Each canonical path ending in {@code /} also
 * answers its bare form, for a request that reaches the app without Caddy's {@code 301}.
 */
@Hidden
@RestController
class OpenGraphController {

    static final MediaType HTML = MediaType.parseMediaType("text/html;charset=UTF-8");
    static final String NO_CACHE = "no-cache";

    private final PreviewPages previews;

    OpenGraphController(PreviewPages previews) {
        this.previews = previews;
    }

    /**
     * The canonical path is {@code /posts/<slug>/} (Phase 2 decision 16); the bare form answers the same, for a request
     * that reaches the app without Caddy's {@code 301}.
     */
    @GetMapping({"/posts/{slug}/", "/posts/{slug}"})
    ResponseEntity<String> renderPostPreviewPage(@PathVariable String slug) {
        return respond(previews.postPage(slug));
    }

    /** A wrong slug moves to the canonical one, the query dropped. */
    @GetMapping("/forum/t/{number}/{slug}")
    ResponseEntity<String> renderThreadPreviewPage(@PathVariable String number, @PathVariable String slug) {
        return respond(previews.threadPage(number, slug));
    }

    @GetMapping("/")
    ResponseEntity<String> renderHomePreviewPage() {
        return respond(previews.fixedPage(FixedPage.HOME));
    }

    @GetMapping({"/posts/", "/posts"})
    ResponseEntity<String> renderPostListPreviewPage() {
        return respond(previews.fixedPage(FixedPage.POSTS));
    }

    @GetMapping({"/gotchas/", "/gotchas"})
    ResponseEntity<String> renderGotchasPreviewPage() {
        return respond(previews.fixedPage(FixedPage.GOTCHAS));
    }

    @GetMapping({"/subscribe/", "/subscribe"})
    ResponseEntity<String> renderSubscribePreviewPage() {
        return respond(previews.fixedPage(FixedPage.SUBSCRIBE));
    }

    @GetMapping({"/search/", "/search"})
    ResponseEntity<String> renderSearchPreviewPage() {
        return respond(previews.fixedPage(FixedPage.SEARCH));
    }

    @GetMapping("/forum")
    ResponseEntity<String> renderForumPreviewPage() {
        return respond(previews.fixedPage(FixedPage.FORUM));
    }

    @GetMapping({"/series/{slug}/", "/series/{slug}"})
    ResponseEntity<String> renderSeriesPreviewPage(@PathVariable String slug) {
        return respond(previews.seriesPage(slug));
    }

    @GetMapping({"/topics/{slug}/", "/topics/{slug}"})
    ResponseEntity<String> renderTopicPreviewPage(@PathVariable String slug) {
        return respond(previews.topicPage(slug));
    }

    @GetMapping({"/about/", "/about"})
    ResponseEntity<String> renderAboutPreviewPage() {
        return respond(previews.sitePage("about"));
    }

    @GetMapping({"/privacy/", "/privacy"})
    ResponseEntity<String> renderPrivacyPreviewPage() {
        return respond(previews.sitePage("privacy"));
    }

    @GetMapping({"/terms/", "/terms"})
    ResponseEntity<String> renderTermsPreviewPage() {
        return respond(previews.sitePage("terms"));
    }

    private static ResponseEntity<String> respond(Preview preview) {
        return switch (preview) {
            case Page page ->
                ResponseEntity.status(page.found() ? HttpStatus.OK : HttpStatus.NOT_FOUND)
                        .contentType(HTML)
                        .header(HttpHeaders.CACHE_CONTROL, NO_CACHE)
                        .body(page.html());
            case Moved moved ->
                ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY)
                        .header(HttpHeaders.LOCATION, moved.path())
                        .header(HttpHeaders.CACHE_CONTROL, NO_CACHE)
                        .build();
            case Unavailable unavailable ->
                ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .header(HttpHeaders.CACHE_CONTROL, NO_CACHE)
                        .build();
        };
    }
}
