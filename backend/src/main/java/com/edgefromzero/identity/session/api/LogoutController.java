package com.edgefromzero.identity.session.api;

import com.edgefromzero.identity.session.application.EndSession;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-05: ends this browser's session. Needs no bearer token; it can only revoke the session whose cookie it holds. */
@RestController
@RequestMapping("/api/v1/auth")
class LogoutController {

    private final EndSession endSession;

    LogoutController(EndSession endSession) {
        this.endSession = endSession;
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@CookieValue(name = RefreshCookie.NAME, required = false) String cookie, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        endSession.logout(cookie);
        RefreshCookie.clear(response);
    }
}
