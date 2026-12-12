package com.edgefromzero.notification.preference.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.preference.application.MyPreferences;
import com.edgefromzero.notification.preference.application.PreferenceView;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-04: the signed-in Member's channel per notification type ({@code /account/preferences}). Any signed-in account
 * ({@code /api/v1/me/**}); the token's permissions decide whether {@code MODERATION_QUEUE} is listed. Every answer is
 * {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/me/notification-preferences")
class MyPreferencesController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyPreferences preferences;

    MyPreferencesController(MyPreferences preferences) {
        this.preferences = preferences;
    }

    @GetMapping
    List<PreferenceView> listMyNotificationPreferences(Authentication authentication, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return preferences.listMyNotificationPreferences(subject(authentication), permissions(authentication));
    }

    @PutMapping("/{type}")
    PreferenceView setMyNotificationPreference(
            Authentication authentication,
            @PathVariable String type,
            @Valid @RequestBody SetPreferenceRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return preferences.setMyNotificationPreference(
                subject(authentication), permissions(authentication), type, request.channel());
    }

    private static Set<String> permissions(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static UUID subject(Authentication authentication) {
        try {
            return UUID.fromString(((Jwt) authentication.getPrincipal()).getSubject());
        } catch (IllegalArgumentException | NullPointerException | ClassCastException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
