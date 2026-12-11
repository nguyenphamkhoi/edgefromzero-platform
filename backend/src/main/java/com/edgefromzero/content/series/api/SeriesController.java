package com.edgefromzero.content.series.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.Editor;
import com.edgefromzero.content.series.application.ManageSeries;
import com.edgefromzero.content.series.application.PublicSeries;
import com.edgefromzero.content.series.application.ReadPublicSeries;
import com.edgefromzero.content.series.application.SeriesDetail;
import com.edgefromzero.content.series.application.SeriesListPage;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
 * CMS-04: the Authors' Series under {@code /api/v1/series} (Phase 2 decision 14; {@code POST_WRITE} on the application
 * methods) and the public Series read.
 */
@RestController
class SeriesController {

    private static final String SERIES = "/api/v1/series";
    private static final String SEES_ALL = "POST_PUBLISH";

    private final ManageSeries series;
    private final ReadPublicSeries publicSeries;

    SeriesController(ManageSeries series, ReadPublicSeries publicSeries) {
        this.series = series;
        this.publicSeries = publicSeries;
    }

    @GetMapping("/api/v1/public/series/{slug}")
    PublicSeries viewPublicSeries(@PathVariable String slug, HttpServletResponse response) {
        var found = publicSeries.viewPublicSeries(slug);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=60");
        return found;
    }

    @GetMapping(SERIES)
    SeriesListPage listSeries(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return series.listSeries(page, size);
    }

    @PostMapping(SERIES)
    @ResponseStatus(HttpStatus.CREATED)
    SeriesDetail createSeries(Authentication authentication, @Valid @RequestBody CreateSeriesRequest request) {
        return series.createSeries(editor(authentication), request.toCommand());
    }

    @GetMapping(SERIES + "/{id}")
    SeriesDetail viewSeries(@PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return series.viewSeries(id);
    }

    @PutMapping(SERIES + "/{id}")
    SeriesDetail editSeries(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody EditSeriesRequest request) {
        return series.editSeries(editor(authentication), id, request.toCommand());
    }

    @DeleteMapping(SERIES + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSeries(@PathVariable UUID id) {
        series.deleteSeries(id);
    }

    @PutMapping(SERIES + "/{id}/lessons/{postId}")
    SeriesDetail placeLesson(
            Authentication authentication,
            @PathVariable UUID id,
            @PathVariable UUID postId,
            @Valid @RequestBody PlaceLessonRequest request) {
        return series.placeLesson(editor(authentication), id, postId, request.position());
    }

    @DeleteMapping(SERIES + "/{id}/lessons/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeLesson(Authentication authentication, @PathVariable UUID id, @PathVariable UUID postId) {
        series.removeLesson(editor(authentication), id, postId);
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
