package com.edgefromzero.content.post.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.PostSummaryPage;
import com.edgefromzero.content.post.application.PublicPost;
import com.edgefromzero.content.post.application.ReadPublicPosts;
import com.edgefromzero.content.redirect.application.FollowRedirects;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    private final FollowRedirects redirects;

    PublicPostController(ReadPublicPosts posts, FollowRedirects redirects) {
        this.posts = posts;
        this.redirects = redirects;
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

    /**
     * CMS-06: an unknown Slug whose old path redirects to a Published Post answers {@code 301} with {@code Location} the
     * new Slug's address (the browser follows it, so the client reads the Post and compares its {@code slug}).
     */
    @GetMapping("/{slug}")
    ResponseEntity<PublicPost> viewPublicPost(@PathVariable String slug) {
        try {
            return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE).body(posts.viewPublicPost(slug));
        } catch (BusinessException notFound) {
            if (notFound.errorCode() != CommonErrorCode.NOT_FOUND) {
                throw notFound;
            }
            var moved = redirects.followPostRedirect(slug).orElseThrow(() -> notFound);
            return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY)
                    .header(HttpHeaders.CACHE_CONTROL, CACHE)
                    .location(URI.create("/api/v1/public/posts/" + moved))
                    .build();
        }
    }
}
