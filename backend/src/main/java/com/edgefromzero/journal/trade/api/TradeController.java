package com.edgefromzero.journal.trade.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.trade.api.TradeRequests.CancelTradeRequest;
import com.edgefromzero.journal.trade.api.TradeRequests.CreateTradeRequest;
import com.edgefromzero.journal.trade.api.TradeRequests.OpenTradeRequest;
import com.edgefromzero.journal.trade.api.TradeRequests.ReplaceTradeExitsRequest;
import com.edgefromzero.journal.trade.api.TradeRequests.TradeExitRequest;
import com.edgefromzero.journal.trade.api.TradeRequests.UpdateTradeRequest;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.application.TradePage;
import com.edgefromzero.journal.trade.application.TradeService;
import com.edgefromzero.journal.trade.application.TradeView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-02: the signed-in Member's Trades. {@code JOURNAL_USE} and the owner check are on the application methods; the
 * account is read from {@code Authentication}, so the generated operations carry no {@code jwt} parameter. Every answer
 * is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/trades")
class TradeController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final TradeService trades;

    TradeController(TradeService trades) {
        this.trades = trades;
    }

    /**
     * The Trade filter (decision 11): {@code accountId} may repeat; {@code from} (inclusive) and {@code to} (exclusive)
     * are ISO-8601 instants applied to the entry time. {@code toReview=true} keeps the closed Trades without a Review,
     * oldest close first (JRN-08).
     */
    @GetMapping
    TradePage listMyTrades(
            Authentication authentication,
            @RequestParam(required = false) @Nullable List<UUID> accountId,
            @RequestParam(required = false) @Nullable UUID instrumentId,
            @RequestParam(required = false) @Nullable UUID setupId,
            @Parameter(schema = @Schema(allowableValues = {"PLANNED", "OPEN", "CLOSED", "CANCELLED"}))
                    @RequestParam(required = false)
                    @Nullable
                    String status,
            @RequestParam(required = false) @Nullable String tag,
            @Parameter(schema = @Schema(format = "date-time")) @RequestParam(required = false) @Nullable String from,
            @Parameter(schema = @Schema(format = "date-time")) @RequestParam(required = false) @Nullable String to,
            @RequestParam(defaultValue = "false") boolean toReview,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        var filter = TradeFilter.of(accountId, instrumentId, setupId, status, tag, from, to);
        return trades.listMyTrades(member(authentication), toReview ? filter.toReviewOnly() : filter, page, size);
    }

    @GetMapping("/{id}")
    TradeView getMyTrade(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.getMyTrade(member(authentication), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TradeView createTrade(
            Authentication authentication,
            @Valid @RequestBody CreateTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.createTrade(
                member(authentication),
                request.status(),
                request.toCommand(),
                TradeExitRequest.toCommands(request.exits()),
                request.plan() == null ? null : request.plan().toCommand());
    }

    @PutMapping("/{id}")
    TradeView updateTrade(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.updateTrade(member(authentication), id, request.version(), request.toCommand());
    }

    @PostMapping("/{id}/open")
    TradeView openTrade(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody OpenTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.openTrade(member(authentication), id, request.version(), request.toCommand());
    }

    @PutMapping("/{id}/exits")
    TradeView replaceTradeExits(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody ReplaceTradeExitsRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.replaceTradeExits(
                member(authentication), id, request.version(), TradeExitRequest.toCommands(request.exits()));
    }

    @PostMapping("/{id}/cancel")
    TradeView cancelTrade(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody CancelTradeRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return trades.cancelTrade(member(authentication), id, request.version());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTrade(Authentication authentication, @PathVariable UUID id) {
        trades.deleteTrade(member(authentication), id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
