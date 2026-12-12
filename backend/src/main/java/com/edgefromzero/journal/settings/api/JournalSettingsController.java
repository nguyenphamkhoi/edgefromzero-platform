package com.edgefromzero.journal.settings.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.settings.application.JournalSettingsView;
import com.edgefromzero.journal.settings.application.MyJournalSettings;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * JRN-05: the signed-in Member's journal settings (decision 16). {@code JOURNAL_USE} is on the application methods;
 * every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/journal/settings")
class JournalSettingsController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyJournalSettings settings;

    JournalSettingsController(MyJournalSettings settings) {
        this.settings = settings;
    }

    /** Every setting; 0 turns a Rule alert off. */
    record SaveJournalSettingsRequest(
            @NotNull Boolean requirePlan,
            @NotNull @Min(0) @Max(1440) Integer minutesAfterLoss,
            @NotNull @Min(0) @Max(100) Integer maxTradesPerDay) {}

    @GetMapping
    JournalSettingsView getJournalSettings(Authentication authentication, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return settings.getJournalSettings(member(authentication));
    }

    @PutMapping
    JournalSettingsView saveJournalSettings(
            Authentication authentication,
            @Valid @RequestBody SaveJournalSettingsRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return settings.saveJournalSettings(
                member(authentication), request.requirePlan(), request.minutesAfterLoss(), request.maxTradesPerDay());
    }

    private static UUID member(Authentication authentication) {
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
