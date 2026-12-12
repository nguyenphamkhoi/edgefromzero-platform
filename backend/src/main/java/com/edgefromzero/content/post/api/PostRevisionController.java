package com.edgefromzero.content.post.api;

import com.edgefromzero.content.post.application.ManagePosts;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.PostView;
import com.edgefromzero.content.post.application.RevisionPage;
import com.edgefromzero.content.post.application.RevisionView;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-03: a Post's Revisions under {@code /api/v1/posts/{id}/revisions}. {@code POST_WRITE} and the own-Post check are
 * on the application methods; {@code POST_PUBLISH} widens them to every Post.
 */
@RestController
@RequestMapping("/api/v1/posts/{id}/revisions")
class PostRevisionController {

    private final PostRevisions revisions;
    private final ManagePosts posts;

    PostRevisionController(PostRevisions revisions, ManagePosts posts) {
        this.revisions = revisions;
        this.posts = posts;
    }

    @GetMapping
    RevisionPage listPostRevisions(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return revisions.listPostRevisions(PostController.editor(authentication), id, page, size);
    }

    @GetMapping("/{number}")
    RevisionView viewPostRevision(
            Authentication authentication,
            @PathVariable UUID id,
            @PathVariable int number,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return revisions.viewPostRevision(PostController.editor(authentication), id, number);
    }

    @PostMapping("/{number}/restore")
    PostView restorePostRevision(
            Authentication authentication,
            @PathVariable UUID id,
            @PathVariable int number,
            @Valid @RequestBody RestorePostRevisionRequest request) {
        return posts.restorePostRevision(PostController.editor(authentication), id, number, request.version());
    }
}
