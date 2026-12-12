package com.edgefromzero.notification.newsletter.kitimport.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.notification.newsletter.kitimport.application.ImportKitSubscribers;
import com.edgefromzero.notification.newsletter.kitimport.application.KitImportActor;
import com.edgefromzero.notification.newsletter.kitimport.application.KitImportResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * MIG-04: the Kit subscriber import. {@code NEWSLETTER_SEND} is checked on the application methods. The upload is read
 * in memory and never stored; the answer holds counts and line numbers, never an address.
 */
@RestController
@RequestMapping("/api/v1/admin/newsletter/subscribers")
class KitImportController {

    /** The largest export read (10 MB, the multipart limit of every upload). */
    static final long MAX_BYTES = 10L * 1024 * 1024;

    private final ImportKitSubscribers imports;
    private final ClientIpResolver clientIps;

    KitImportController(ImportKitSubscribers imports, ClientIpResolver clientIps) {
        this.imports = imports;
        this.clientIps = clientIps;
    }

    /**
     * A dry run ({@code dryRun=true}, the default: counts only, nothing stored) or the import. {@code assumeConfirmed}
     * reads every row as confirmed when the file has no status column.
     */
    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    KitImportResult importKitSubscribers(
            Authentication authentication,
            @RequestPart(name = "file", required = false) @Nullable MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean assumeConfirmed,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var actor = actor(authentication, http);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "file is required.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(StorageErrorCode.IMAGE_TOO_LARGE, "The file is larger than 10 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
        return dryRun
                ? imports.dryRunKitImport(content, assumeConfirmed)
                : imports.importKitSubscribers(actor, content, assumeConfirmed);
    }

    private KitImportActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new KitImportActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
