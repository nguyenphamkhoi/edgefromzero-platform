package com.edgefromzero.content.sitepage.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.sitepage.application.ManageSitePages;
import com.edgefromzero.content.sitepage.application.PageEditor;
import com.edgefromzero.content.sitepage.application.PublicSitePageView;
import com.edgefromzero.content.sitepage.application.ReadSitePages;
import com.edgefromzero.content.sitepage.application.SitePageListItem;
import com.edgefromzero.content.sitepage.application.SitePageView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * CMS-18: the Administrators' Site page editor and the public read. {@code SITE_SETTINGS} is checked on the application
 * methods; the account is read from {@code Authentication}.
 */
@RestController
class SitePageController {

    private static final String ADMIN = "/api/v1/admin/pages";

    private final ManageSitePages pages;
    private final ReadSitePages publicPages;
    private final ClientIpResolver clientIps;

    SitePageController(ManageSitePages pages, ReadSitePages publicPages, ClientIpResolver clientIps) {
        this.pages = pages;
        this.publicPages = publicPages;
        this.clientIps = clientIps;
    }

    @GetMapping("/api/v1/public/pages/{slug}")
    PublicSitePageView readSitePage(@PathVariable String slug, HttpServletResponse response) {
        var page = publicPages.readSitePage(slug);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=60");
        return page;
    }

    @GetMapping(ADMIN)
    List<SitePageListItem> listSitePages(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return pages.listSitePages();
    }

    @GetMapping(ADMIN + "/{slug}")
    SitePageView findSitePageForEdit(@PathVariable String slug, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return pages.findSitePageForEdit(slug);
    }

    @PutMapping(ADMIN + "/{slug}")
    SitePageView saveSitePage(
            Authentication authentication,
            @PathVariable String slug,
            @Valid @RequestBody SaveSitePageRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return pages.saveSitePage(
                editor(authentication, http), slug, request.title(), request.bodyHtml(), request.version());
    }

    private PageEditor editor(Authentication authentication, HttpServletRequest http) {
        try {
            return new PageEditor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
