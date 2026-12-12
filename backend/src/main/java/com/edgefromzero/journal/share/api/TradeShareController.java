package com.edgefromzero.journal.share.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.share.application.TradeSharePage;
import com.edgefromzero.journal.share.application.TradeSharePreview;
import com.edgefromzero.journal.share.application.TradeShareView;
import com.edgefromzero.journal.share.application.TradeShares;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-15: the signed-in Member's Shared trades. The permissions and the owner check are on the application methods;
 * the account is read from {@code Authentication}. Every answer is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal")
class TradeShareController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final TradeShares shares;

    TradeShareController(TradeShares shares) {
        this.shares = shares;
    }

    /**
     * What the owner ticks for a Shared trade.
     *
     * @param fields the texts to post, a subset of THESIS, CONFLUENCES, HTF_CONTEXT, INVALIDATION, WENT_WELL, LESSON
     * @param imageIds the Trade's file images to post, at most 6, in this order
     */
    record ShareTradeRequest(
            @NotNull
            @Size(max = 6)
            @ArraySchema(
                    schema =
                            @Schema(
                                    allowableValues = {
                                        "THESIS",
                                        "CONFLUENCES",
                                        "HTF_CONTEXT",
                                        "INVALIDATION",
                                        "WENT_WELL",
                                        "LESSON"
                                    }))
            List<String> fields,

            @NotNull @Size(max = 6) List<UUID> imageIds) {}

    @PostMapping("/trades/{id}/share-preview")
    TradeSharePreview previewTradeShare(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody ShareTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return shares.previewTradeShare(member(authentication), id, request.fields(), request.imageIds());
    }

    @PostMapping("/trades/{id}/shares")
    @ResponseStatus(HttpStatus.CREATED)
    TradeShareView shareTrade(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody ShareTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return shares.shareTrade(member(authentication), id, request.fields(), request.imageIds());
    }

    @GetMapping("/shares")
    TradeSharePage listMyShares(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return shares.listMyShares(member(authentication), page, size);
    }

    @PostMapping("/shares/{id}/unshare")
    TradeShareView unshareTrade(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return shares.unshareTrade(member(authentication), id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
