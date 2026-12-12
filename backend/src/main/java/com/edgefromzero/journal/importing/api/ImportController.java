package com.edgefromzero.journal.importing.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.importing.application.ImportErrorCode;
import com.edgefromzero.journal.importing.application.ImportTrades;
import com.edgefromzero.journal.importing.application.ImportViews.ImportBatchPage;
import com.edgefromzero.journal.importing.application.ImportViews.ImportDetail;
import com.edgefromzero.journal.importing.application.ImportViews.ImportResult;
import com.edgefromzero.journal.importing.application.ImportViews.UndoResult;
import com.edgefromzero.journal.importing.domain.ReportReader;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * JRN-03: the signed-in Member's report imports. {@code JOURNAL_USE} and the owner check are on the application methods;
 * the account is read from {@code Authentication}. Every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal")
class ImportController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final ImportTrades imports;

    ImportController(ImportTrades imports) {
        this.imports = imports;
    }

    /**
     * A dry run ({@code dryRun=true}, the default: {@code 200}, nothing written) or the import ({@code 201} with the
     * batch). The format is read from the file's content; at most 5 MB.
     */
    @PostMapping(path = "/accounts/{id}/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ApiResponse(responseCode = "200", description = "The dry run: every row's outcome, nothing written")
    @ApiResponse(responseCode = "201", description = "The import: the batch and every row's outcome")
    ResponseEntity<ImportResult> importTradeReport(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestPart(name = "file", required = false) @Nullable MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean confirmAccount) {
        if (file == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "file is required.");
        }
        if (file.getSize() > ReportReader.MAX_BYTES) {
            throw new BusinessException(
                    ImportErrorCode.IMPORT_FILE_TOO_LARGE, "The file is larger than 5 MB; import it in parts.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
        var result = imports.importTradeReport(
                member(authentication), id, file.getOriginalFilename(), content, dryRun, confirmAccount);
        return ResponseEntity.status(dryRun ? HttpStatus.OK : HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE)
                .body(result);
    }

    @GetMapping("/imports")
    ImportBatchPage listMyImports(
            Authentication authentication,
            @RequestParam(required = false) @Nullable UUID accountId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return imports.listMyImports(member(authentication), accountId, page, size);
    }

    @GetMapping("/imports/{id}")
    ImportDetail getMyImport(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return imports.getMyImport(member(authentication), id);
    }

    @PostMapping("/imports/{id}/undo")
    UndoResult undoImport(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return imports.undoImport(member(authentication), id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
