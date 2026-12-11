package com.edgefromzero.content.post.api;

import com.edgefromzero.content.post.application.BrowsePublicPosts;
import com.edgefromzero.content.post.application.GotchaPage;
import com.edgefromzero.content.post.application.TopicPostPage;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** CMS-05: the Topic page and the Gotchas list, Published Posts only, for every visitor. */
@RestController
class PublicBrowseController {

    private static final String CACHE = "public, max-age=60";

    private final BrowsePublicPosts browse;

    PublicBrowseController(BrowsePublicPosts browse) {
        this.browse = browse;
    }

    @GetMapping("/api/v1/public/topics/{slug}/posts")
    TopicPostPage listTopicPosts(
            @PathVariable String slug,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        var result = browse.listTopicPosts(slug, page, size);
        response.setHeader(HttpHeaders.CACHE_CONTROL, CACHE);
        return result;
    }

    @GetMapping("/api/v1/public/gotchas")
    GotchaPage listGotchas(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        var result = browse.listGotchas(page, size);
        response.setHeader(HttpHeaders.CACHE_CONTROL, CACHE);
        return result;
    }
}
