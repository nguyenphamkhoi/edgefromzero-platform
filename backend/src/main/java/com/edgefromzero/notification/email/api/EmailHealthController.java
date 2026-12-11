package com.edgefromzero.notification.email.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.notification.email.application.EmailHealth;
import com.edgefromzero.notification.email.application.EmailHealth.DeliveryPage;
import com.edgefromzero.notification.email.application.EmailHealth.DeliveryView;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ADM-06: failed email deliveries for Administrators. {@code EMAIL_HEALTH} is checked on the application methods; the
 * status arrives as text and is checked there, so a wrong value is {@code 400 VALIDATION_FAILED}.
 */
@RestController
@RequestMapping("/api/v1/admin/email-deliveries")
class EmailHealthController {

    private final EmailHealth emailHealth;
    private final ClientIpResolver clientIps;

    EmailHealthController(EmailHealth emailHealth, ClientIpResolver clientIps) {
        this.emailHealth = emailHealth;
        this.clientIps = clientIps;
    }

    @GetMapping
    DeliveryPage listFailedDeliveries(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String template,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return emailHealth.listFailedDeliveries(blankToNull(status), blankToNull(template), page, size);
    }

    @PostMapping("/{id}/retry")
    DeliveryView retryDelivery(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        return emailHealth.retryDelivery(actor(authentication, http), id);
    }

    @PostMapping("/{id}/discard")
    DeliveryView discardDelivery(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        return emailHealth.discardDelivery(actor(authentication, http), id);
    }

    private EmailHealth.StaffActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new EmailHealth.StaffActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
