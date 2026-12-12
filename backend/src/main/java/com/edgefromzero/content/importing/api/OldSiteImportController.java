package com.edgefromzero.content.importing.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.content.importing.application.ImportActor;
import com.edgefromzero.content.importing.application.ImportOldSite;
import com.edgefromzero.content.importing.application.PostImportResult;
import com.edgefromzero.content.importing.application.SeriesImportResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * MIG-01: the import of the old site's Series and posts from the admin area (ADR 0033). {@code POST_PUBLISH} with TOTP
 * is checked on the application methods. A refused item is a {@code 200} with its reasons; a malformed request a
 * {@code 400}; a request over 60 MB a {@code 413}.
 */
@RestController
@RequestMapping("/api/v1/admin/content/import")
class OldSiteImportController {

    private final ImportOldSite importer;
    private final ClientIpResolver clientIps;

    OldSiteImportController(ImportOldSite importer, ClientIpResolver clientIps) {
        this.importer = importer;
        this.clientIps = clientIps;
    }

    @PostMapping(path = "/series", consumes = MediaType.APPLICATION_JSON_VALUE)
    SeriesImportResult importOldSiteSeries(
            Authentication authentication, @Valid @RequestBody ImportSeriesRequest request, HttpServletRequest http) {
        return importer.importOldSiteSeries(actor(authentication, http), request.dryRun(), request.toSources());
    }

    @PostMapping(path = "/posts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    PostImportResult importOldSitePost(
            Authentication authentication,
            @RequestParam boolean dryRun,
            @Valid @RequestPart("post") ImportPostRequest post,
            @RequestPart(name = "images", required = false) @Nullable List<MultipartFile> images,
            HttpServletRequest http) {
        return importer.importOldSitePost(actor(authentication, http), dryRun, post.toSource(), files(images));
    }

    /** The image files by their name (the multipart filename). */
    private static Map<String, byte[]> files(List<MultipartFile> images) {
        var files = new HashMap<String, byte[]>();
        if (images == null) {
            return files;
        }
        for (var image : images) {
            try {
                files.put(String.valueOf(image.getOriginalFilename()), image.getBytes());
            } catch (IOException e) {
                throw new UncheckedIOException("Could not read the upload", e);
            }
        }
        return files;
    }

    private ImportActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new ImportActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
