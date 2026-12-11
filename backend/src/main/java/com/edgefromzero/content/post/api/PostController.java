package com.edgefromzero.content.post.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.post.application.Editor;
import com.edgefromzero.content.post.application.ManagePosts;
import com.edgefromzero.content.post.application.PostPage;
import com.edgefromzero.content.post.application.PostView;
import com.edgefromzero.content.post.application.PostWorkflow;
import com.edgefromzero.content.post.application.WorkflowActor;
import com.edgefromzero.content.post.domain.PostStatus;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-01: Author editing under {@code /api/v1/posts} (Phase 2 decision 14). {@code POST_WRITE} and the own-Post check
 * are on the application methods; the token's {@code POST_PUBLISH} only widens what they reach. CMS-02 adds the
 * Publishing workflow's four actions ({@code POST_SUBMIT}, {@code POST_PUBLISH}).
 */
@RestController
@RequestMapping("/api/v1/posts")
class PostController {

    private static final String SEES_ALL = "POST_PUBLISH";

    private final ManagePosts posts;
    private final PostWorkflow workflow;
    private final ClientIpResolver clientIps;

    PostController(ManagePosts posts, PostWorkflow workflow, ClientIpResolver clientIps) {
        this.posts = posts;
        this.workflow = workflow;
        this.clientIps = clientIps;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PostView createPost(Authentication authentication, @Valid @RequestBody CreatePostRequest request) {
        return posts.createPost(editor(authentication), request.toCommand());
    }

    @PutMapping("/{id}")
    PostView editPost(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody EditPostRequest request) {
        return posts.editPost(editor(authentication), id, request.version(), request.toCommand());
    }

    @GetMapping("/{id}")
    PostView findPost(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return posts.findPost(editor(authentication), id);
    }

    @GetMapping
    PostPage searchStaffPosts(
            Authentication authentication,
            @Parameter(schema = @Schema(allowableValues = {"mine", "all"})) @RequestParam(defaultValue = "mine")
                    String scope,
            // A string, so an unknown value is 400 VALIDATION_FAILED like every other filter error.
            @Parameter(schema = @Schema(implementation = PostStatus.class)) @RequestParam(required = false) @Nullable
                    String status,
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return posts.searchStaffPosts(editor(authentication), scope, status, q, page, size);
    }

    @PostMapping("/{id}/submit")
    PostView submitPost(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        return workflow.submitPost(actor(authentication, http), id);
    }

    @PostMapping("/{id}/approve")
    PostView approvePost(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestBody(required = false) @Nullable ApprovePostRequest request,
            HttpServletRequest http) {
        var publishAt = request == null ? null : request.publishAt();
        return workflow.approvePost(actor(authentication, http), id, publishAt);
    }

    @PostMapping("/{id}/send-back")
    PostView sendBackPost(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody SendBackPostRequest request,
            HttpServletRequest http) {
        return workflow.sendBackPost(actor(authentication, http), id, request.comment());
    }

    @PostMapping("/{id}/unpublish")
    PostView unpublishPost(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        return workflow.unpublishPost(actor(authentication, http), id);
    }

    private WorkflowActor actor(Authentication authentication, HttpServletRequest http) {
        var editor = editor(authentication);
        return new WorkflowActor(editor.id(), editor.seesAll(), clientIps.resolve(http));
    }

    private static Editor editor(Authentication authentication) {
        try {
            var seesAll = authentication.getAuthorities().stream()
                    .anyMatch(authority -> SEES_ALL.equals(authority.getAuthority()));
            return new Editor(UUID.fromString(authentication.getName()), seesAll);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
