package com.edgefromzero.content.preview.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.preview.application.PostPreview;
import com.edgefromzero.content.preview.application.PreviewActor;
import com.edgefromzero.content.preview.application.PreviewLink;
import com.edgefromzero.content.preview.application.ReadPostPreview;
import com.edgefromzero.content.preview.application.SharePostPreview;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-15: an Author shares a Preview link ({@code POST_WRITE} and the own-Post check on the application method), and
 * anyone holding its token reads the pinned Revision. The token travels in a POST body, never in a URL (ADR 0026). The
 * read's answer, the {@code 404} included, is never cached, never indexed and sends no {@code Referer}.
 */
@RestController
class PostPreviewController {

    private static final String SEES_ALL = "POST_PUBLISH";

    private final SharePostPreview share;
    private final ReadPostPreview read;
    private final ClientIpResolver clientIps;

    PostPreviewController(SharePostPreview share, ReadPostPreview read, ClientIpResolver clientIps) {
        this.share = share;
        this.read = read;
        this.clientIps = clientIps;
    }

    @PostMapping("/api/v1/posts/{id}/preview-links")
    @ResponseStatus(HttpStatus.CREATED)
    PreviewLink sharePostPreview(
            Authentication authentication,
            @PathVariable UUID id,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return share.sharePostPreview(actor(authentication, http), id);
    }

    /** The headers are set before the read, so the refusals carry them too. */
    @PostMapping("/api/v1/public/preview")
    PostPreview readPostPreview(@RequestBody ReadPostPreviewRequest request, HttpServletResponse response) {
        response.setHeader("X-Robots-Tag", "noindex, nofollow");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        return read.readPostPreview(request.token());
    }

    private PreviewActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            var seesAll = authentication.getAuthorities().stream()
                    .anyMatch(authority -> SEES_ALL.equals(authority.getAuthority()));
            return new PreviewActor(UUID.fromString(authentication.getName()), seesAll, clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
