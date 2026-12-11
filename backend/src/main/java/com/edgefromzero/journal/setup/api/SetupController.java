package com.edgefromzero.journal.setup.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.setup.application.MySetups;
import com.edgefromzero.journal.setup.application.SetupPage;
import com.edgefromzero.journal.setup.application.SetupView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-04: the signed-in Member's Setups. {@code JOURNAL_USE} and the owner check are on the application methods; the
 * account is read from {@code Authentication}, so the generated operations carry no {@code jwt} parameter. Every answer
 * is {@code private, no-store} (journal content).
 */
@RestController
@RequestMapping("/api/v1/journal/setups")
class SetupController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MySetups setups;

    SetupController(MySetups setups) {
        this.setups = setups;
    }

    @GetMapping
    SetupPage listMySetups(
            Authentication authentication,
            @Parameter(
                            schema =
                                    @Schema(
                                            allowableValues = {"true", "false", "all"},
                                            defaultValue = "true"))
                    @RequestParam(defaultValue = "true")
                    String active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return setups.listMySetups(member(authentication), active, page, size);
    }

    @GetMapping("/{id}")
    SetupView getMySetup(Authentication authentication, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return setups.getMySetup(member(authentication), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SetupView createSetup(
            Authentication authentication,
            @Valid @RequestBody CreateSetupRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return setups.createSetup(member(authentication), request.toCommand());
    }

    @PutMapping("/{id}")
    SetupView updateSetup(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSetupRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return setups.updateSetup(member(authentication), id, request.version(), request.active(), request.toCommand());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteSetup(Authentication authentication, @PathVariable UUID id) {
        setups.deleteSetup(member(authentication), id);
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
