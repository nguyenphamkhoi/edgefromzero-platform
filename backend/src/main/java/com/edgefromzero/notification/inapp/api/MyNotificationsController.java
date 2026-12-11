package com.edgefromzero.notification.inapp.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.inapp.application.MarkedCount;
import com.edgefromzero.notification.inapp.application.MyNotifications;
import com.edgefromzero.notification.inapp.application.NotificationPage;
import com.edgefromzero.notification.inapp.application.UnreadCount;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-01: the signed-in Member's Notifications (the bell and {@code /account/notifications}). Any signed-in account,
 * a staff token without MFA included ({@code /api/v1/me/**}); every answer is {@code private, no-store}.
 */
@RestController
@RequestMapping("/api/v1/me/notifications")
class MyNotificationsController {

    private static final String PRIVATE_NO_STORE = "private, no-store";

    private final MyNotifications notifications;

    MyNotificationsController(MyNotifications notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    NotificationPage listMyNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return notifications.listMyNotifications(subject(jwt), unreadOnly, page, size);
    }

    @GetMapping("/unread-count")
    UnreadCount countMyUnreadNotifications(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return notifications.countMyUnreadNotifications(subject(jwt));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markNotificationRead(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        notifications.markNotificationRead(subject(jwt), id);
    }

    @PostMapping("/read-all")
    MarkedCount markAllNotificationsRead(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, PRIVATE_NO_STORE);
        return notifications.markAllNotificationsRead(subject(jwt));
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
