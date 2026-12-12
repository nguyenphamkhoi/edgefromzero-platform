package com.edgefromzero.notification.digest.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.digest.application.DigestSettingsView;
import com.edgefromzero.notification.digest.application.MyDigestSettings;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-05: the signed-in Member's digest frequency ({@code /account/preferences}). Any signed-in account
 * ({@code /api/v1/me/**}); every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/me/digest-settings")
class MyDigestSettingsController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyDigestSettings settings;

    MyDigestSettingsController(MyDigestSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    DigestSettingsView getMyDigestSettings(Authentication authentication, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return settings.getMyDigestSettings(subject(authentication));
    }

    @PutMapping
    DigestSettingsView setMyDigestFrequency(
            Authentication authentication,
            @Valid @RequestBody SetDigestFrequencyRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return settings.setMyDigestFrequency(subject(authentication), request.frequency());
    }

    private static UUID subject(Authentication authentication) {
        try {
            return UUID.fromString(((Jwt) authentication.getPrincipal()).getSubject());
        } catch (IllegalArgumentException | NullPointerException | ClassCastException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
