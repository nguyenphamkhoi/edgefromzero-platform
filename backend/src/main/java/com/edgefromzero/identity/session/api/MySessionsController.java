package com.edgefromzero.identity.session.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.session.application.EndSession;
import com.edgefromzero.identity.session.application.ManageSessions;
import com.edgefromzero.identity.session.application.ManageSessions.MySession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in member's sessions: log out everywhere (IDN-05), the list and the single revoke (IDN-14). */
@RestController
@RequestMapping("/api/v1/me/sessions")
class MySessionsController {

    private final EndSession endSession;
    private final ManageSessions sessions;
    private final ClientIpResolver clientIps;

    MySessionsController(EndSession endSession, ManageSessions sessions, ClientIpResolver clientIps) {
        this.endSession = endSession;
        this.sessions = sessions;
        this.clientIps = clientIps;
    }

    /** IDN-14: the live sessions of the token's subject, most recently used first; {@code current} marks this one. */
    @GetMapping
    List<MySession> listMySessions(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return sessions.list(subject(jwt), sessionId(jwt));
    }

    /**
     * IDN-14: ends one session of the token's subject; another member's or an unknown one is {@code 404}. Ending the
     * session of this very token behaves as a logout: the cookie is cleared too.
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeMySession(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        sessions.revoke(subject(jwt), id, clientIps.resolve(http));
        if (id.equals(sessionId(jwt))) {
            RefreshCookie.clear(response);
        }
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

    private static UUID sessionId(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getClaimAsString("sid"));
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }
}
