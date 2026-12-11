package com.edgefromzero.content.redirect.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.post.application.PostSlugs;
import com.edgefromzero.content.post.application.PostView;
import com.edgefromzero.content.redirect.application.ManageRedirects;
import com.edgefromzero.content.redirect.application.RedirectActor;
import com.edgefromzero.content.redirect.application.RedirectPage;
import com.edgefromzero.content.redirect.application.RedirectView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-06: the slug change of a published Post and the Redirect table, for Administrators. {@code REDIRECT_MANAGE} is
 * checked on the application methods; the account is read from {@code Authentication}.
 */
@RestController
class RedirectController {

    private static final String REDIRECTS = "/api/v1/admin/redirects";

    private final PostSlugs slugs;
    private final ManageRedirects redirects;
    private final ClientIpResolver clientIps;

    RedirectController(PostSlugs slugs, ManageRedirects redirects, ClientIpResolver clientIps) {
        this.slugs = slugs;
        this.redirects = redirects;
        this.clientIps = clientIps;
    }

    @PutMapping("/api/v1/admin/posts/{id}/slug")
    PostView changePostSlug(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody ChangePostSlugRequest request,
            HttpServletRequest http) {
        return slugs.changePostSlug(actor(authentication, http), id, request.newSlug(), request.version());
    }

    @GetMapping(REDIRECTS)
    RedirectPage searchRedirects(
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return redirects.searchRedirects(q, page, size);
    }

    @PostMapping(REDIRECTS)
    @ResponseStatus(HttpStatus.CREATED)
    RedirectView createRedirect(
            Authentication authentication, @Valid @RequestBody CreateRedirectRequest request, HttpServletRequest http) {
        return redirects.createRedirect(actor(authentication, http), request.fromPath(), request.toPath());
    }

    @PutMapping(REDIRECTS + "/{id}")
    RedirectView updateRedirect(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateRedirectRequest request,
            HttpServletRequest http) {
        return redirects.updateRedirect(actor(authentication, http), id, request.toPath());
    }

    @DeleteMapping(REDIRECTS + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRedirect(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        redirects.deleteRedirect(actor(authentication, http), id);
    }

    private RedirectActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new RedirectActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
