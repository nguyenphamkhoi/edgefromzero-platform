package com.edgefromzero.journal.image.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.image.api.TradeImageRequests.AddTradeImageLinkRequest;
import com.edgefromzero.journal.image.api.TradeImageRequests.UpdateTradeImageRequest;
import com.edgefromzero.journal.image.application.JournalStorageView;
import com.edgefromzero.journal.image.application.TradeImageView;
import com.edgefromzero.journal.image.application.TradeImages;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * JRN-06: the signed-in Member's Trade screenshots and storage usage. {@code JOURNAL_USE} and the owner check are on the
 * application methods; the account is read from {@code Authentication}. Every answer is {@code private, no-store}; the
 * bytes of a file are served only here, never under {@code /media}.
 */
@RestController
@RequestMapping("/api/v1/journal")
class TradeImageController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final TradeImages images;

    TradeImageController(TradeImages images) {
        this.images = images;
    }

    @PostMapping(path = "/trades/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TradeImageView uploadTradeImage(
            Authentication authentication,
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file,
            @Schema(allowableValues = {"BEFORE_ENTRY", "AT_ENTRY", "AT_EXIT", "REVIEW"}) @RequestParam("stage")
                    String stage,
            @RequestParam(name = "caption", required = false) @Nullable String caption,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        try (var content = file.getInputStream()) {
            return images.uploadTradeImage(member(authentication), id, content, stage, caption);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    @PostMapping("/trades/{id}/image-links")
    @ResponseStatus(HttpStatus.CREATED)
    TradeImageView addTradeImageLink(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody AddTradeImageLinkRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return images.addTradeImageLink(member(authentication), id, request.url(), request.stage(), request.caption());
    }

    @GetMapping("/trades/{id}/images")
    List<TradeImageView> listTradeImages(
            Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return images.listTradeImages(member(authentication), id);
    }

    @PutMapping("/images/{id}")
    TradeImageView updateTradeImage(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTradeImageRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return images.updateTradeImage(member(authentication), id, request.stage(), request.caption());
    }

    /** The bytes of an image file, after the owner check; {@code nosniff}, so a browser never reads them as another type. */
    @GetMapping("/images/{id}/content")
    @ApiResponse(
            responseCode = "200",
            content = {
                @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")),
                @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))
            })
    ResponseEntity<Resource> getTradeImageContent(Authentication authentication, @PathVariable UUID id) {
        var content = images.getTradeImageContent(member(authentication), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.size())
                .header(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE)
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(content.content()));
    }

    @DeleteMapping("/images/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTradeImage(Authentication authentication, @PathVariable UUID id) {
        images.deleteTradeImage(member(authentication), id);
    }

    @GetMapping("/storage")
    JournalStorageView getJournalStorage(Authentication authentication, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return images.getJournalStorage(member(authentication));
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
