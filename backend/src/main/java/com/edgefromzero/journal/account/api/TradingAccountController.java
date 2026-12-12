package com.edgefromzero.journal.account.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.account.application.ManageTradingAccounts;
import com.edgefromzero.journal.account.application.TradingAccountPage;
import com.edgefromzero.journal.account.application.TradingAccountView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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

/** JRN-01: the caller's Trading accounts. {@code JOURNAL_USE} and the owner check are on the application methods. */
@RestController
@RequestMapping("/api/v1/journal/accounts")
class TradingAccountController {

    private final ManageTradingAccounts accounts;

    TradingAccountController(ManageTradingAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    TradingAccountPage listMyTradingAccounts(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(schema = @Schema(allowableValues = {"false", "true", "all"}))
                    @RequestParam(defaultValue = "false")
                    String archived,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return accounts.listMyTradingAccounts(subject(jwt), archived, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    TradingAccountView createTradingAccount(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateTradingAccountRequest request) {
        return accounts.createTradingAccount(subject(jwt), request.toCommand());
    }

    @PutMapping("/{id}")
    TradingAccountView updateTradingAccount(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTradingAccountRequest request) {
        return accounts.updateTradingAccount(
                subject(jwt), id, request.version(), request.toCommand(), request.archived());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTradingAccount(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        accounts.deleteTradingAccount(subject(jwt), id);
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
