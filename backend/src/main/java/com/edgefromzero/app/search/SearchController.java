package com.edgefromzero.app.search;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** CMS-09: the public site search over Published Posts and visible forum Threads (ADR 0015). */
@RestController
class SearchController {

    private final SiteSearch search;

    SearchController(SiteSearch search) {
        this.search = search;
    }

    @GetMapping("/api/v1/public/search")
    SiteSearchResult searchSite(
            @Parameter(description = "2 to 100 characters after trimming") @RequestParam(defaultValue = "") String q,
            @Parameter(
                            schema =
                                    @Schema(
                                            allowableValues = {"posts", "forum", "all"},
                                            defaultValue = "all"))
                    @RequestParam(defaultValue = "all")
                    String scope,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return search.searchSite(q, scope, page, size);
    }
}
