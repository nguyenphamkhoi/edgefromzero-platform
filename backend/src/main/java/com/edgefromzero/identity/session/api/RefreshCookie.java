package com.edgefromzero.identity.session.api;

import com.edgefromzero.identity.session.application.SessionStarter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * The refresh cookie (ARCHITECTURE 7.1): {@code HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth; Max-Age=30 days}.
 * The one place that writes it, for every endpoint that starts or rotates a session.
 */
public final class RefreshCookie {

    public static final String NAME = "efz_refresh";
    public static final String PATH = "/api/v1/auth";

    private RefreshCookie() {}

    public static void write(HttpServletResponse response, String rawRefreshToken) {
        var cookie = ResponseCookie.from(NAME, rawRefreshToken)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(PATH)
                .maxAge(SessionStarter.REFRESH_LIFETIME)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /** Expires the cookie in the browser (token reuse, logout). */
    public static void clear(HttpServletResponse response) {
        var cookie = ResponseCookie.from(NAME, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path(PATH)
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
