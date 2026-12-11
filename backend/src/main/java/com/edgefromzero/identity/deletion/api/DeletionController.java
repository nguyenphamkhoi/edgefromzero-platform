package com.edgefromzero.identity.deletion.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.deletion.application.RequestDeletion;
import com.edgefromzero.identity.session.api.RefreshCookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * IDN-13: the signed-in member deletes their own account. The account is always the token's subject, never a path id.
 * There is no cancel endpoint: a completed login cancels (plan decision 23). The request ends every session, so this
 * browser's refresh cookie is cleared.
 */
@RestController
@RequestMapping("/api/v1/me/deletion")
class DeletionController {

    private final RequestDeletion deletion;
    private final ClientIpResolver clientIps;

    DeletionController(RequestDeletion deletion, ClientIpResolver clientIps) {
        this.deletion = deletion;
        this.clientIps = clientIps;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    DeletionScheduledResponse requestMyDeletion(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody(required = false) DeletionRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var scheduled = deletion.request(
                subject(jwt), sessionId(jwt), request == null ? null : request.password(), clientIps.resolve(http));
        RefreshCookie.clear(response);
        return new DeletionScheduledResponse(scheduled.deletionDueAt());
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }

    private static UUID sessionId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getClaimAsString("sid"));
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }
}
