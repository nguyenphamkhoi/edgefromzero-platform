package com.edgefromzero.admin.sitesettings.api;

import com.edgefromzero.admin.sitesettings.application.ManageSiteSettings;
import com.edgefromzero.admin.sitesettings.application.PublicSiteQuery;
import com.edgefromzero.admin.sitesettings.application.PublicSiteView;
import com.edgefromzero.admin.sitesettings.application.SettingInvalidException;
import com.edgefromzero.admin.sitesettings.application.StaffActor;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler.FieldProblem;
import com.edgefromzero.common.error.Problems;
import com.edgefromzero.common.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-05: the Administrators' site settings and the public site data. {@code SITE_SETTINGS} is checked on the
 * application methods; the account is read from {@code Authentication}.
 */
@RestController
class SiteSettingsController {

    private static final String ADMIN = "/api/v1/admin/settings";

    private final ManageSiteSettings settings;
    private final PublicSiteQuery publicSite;
    private final ClientIpResolver clientIps;

    SiteSettingsController(ManageSiteSettings settings, PublicSiteQuery publicSite, ClientIpResolver clientIps) {
        this.settings = settings;
        this.publicSite = publicSite;
        this.clientIps = clientIps;
    }

    @GetMapping(ADMIN)
    SiteSettingsResponse readSettings(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new SiteSettingsResponse(settings.readSettings());
    }

    @PutMapping(ADMIN)
    SiteSettingsResponse updateSettings(
            Authentication authentication,
            @Valid @RequestBody UpdateSiteSettingsRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new SiteSettingsResponse(settings.updateSettings(actor(authentication, http), request.values()));
    }

    @GetMapping("/api/v1/public/site")
    PublicSiteView readPublicSite(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=60");
        return publicSite.readPublicSite();
    }

    /** {@code 400 SETTING_INVALID} with the rejected key in {@code errors}, as {@code VALIDATION_FAILED} names fields. */
    @ExceptionHandler(SettingInvalidException.class)
    ResponseEntity<ProblemDetail> handleSettingInvalid(SettingInvalidException exception) {
        var problem = Problems.of(exception.errorCode(), exception.getMessage());
        problem.setProperty("errors", List.of(new FieldProblem(exception.key(), exception.getMessage())));
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private StaffActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new StaffActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
