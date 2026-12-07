package com.edgefromzero.identity.session.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.session.application.EndSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-05: the signed-in member's sessions (IDN-14 adds the list and the single revoke). */
@RestController
@RequestMapping("/api/v1/me/sessions")
class MySessionsController {

    private final EndSession endSession;
    private final ClientIpResolver clientIps;

    MySessionsController(EndSession endSession, ClientIpResolver clientIps) {
        this.endSession = endSession;
        this.clientIps = clientIps;
    }

    /** Log out everywhere: revokes every session of the token's subject and clears this browser's cookie. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logoutEverywhere(@AuthenticationPrincipal Jwt jwt, HttpServletRequest http, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        endSession.logoutEverywhere(subject(jwt), clientIps.resolve(http));
        RefreshCookie.clear(response);
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
