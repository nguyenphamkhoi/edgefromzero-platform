package com.edgefromzero.content.post.api;

import com.edgefromzero.content.post.application.PostSummaryPage;
import com.edgefromzero.content.post.application.PublicPost;
import com.edgefromzero.content.post.application.ReadPublicPosts;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** CMS-12: the public blog reads, Published Posts only, for every visitor. */
@RestController
@RequestMapping("/api/v1/public/posts")
class PublicPostController {

    private static final String CACHE = "public, max-age=60";

    private final ReadPublicPosts posts;

    PublicPostController(ReadPublicPosts posts) {
        this.posts = posts;
    }

    @GetMapping
    PostSummaryPage listPublicPosts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        var result = posts.listPublicPosts(page, size);
        response.setHeader(HttpHeaders.CACHE_CONTROL, CACHE);
        return result;
    }

    @GetMapping("/{slug}")
    PublicPost viewPublicPost(@PathVariable String slug, HttpServletResponse response) {
        var post = posts.viewPublicPost(slug);
        response.setHeader(HttpHeaders.CACHE_CONTROL, CACHE);
        return post;
    }
}
