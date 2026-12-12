package com.edgefromzero.notification.preference.api;

import com.edgefromzero.notification.preference.application.Unsubscribe;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-04: one-click unsubscribe without a login (ADR 0030). Mail clients POST here with the body
 * {@code List-Unsubscribe=One-Click} (RFC 8058); the {@code /unsubscribe} page POSTs with an empty body. The body is
 * not read, and the answer is {@code 200 {}} for every token, so it cannot tell a valid token from an invalid one.
 */
@RestController
@RequestMapping("/api/v1/public/unsubscribe")
class UnsubscribeController {

    private final Unsubscribe unsubscribe;

    UnsubscribeController(Unsubscribe unsubscribe) {
        this.unsubscribe = unsubscribe;
    }

    @PostMapping("/{token}")
    Map<String, Object> unsubscribeByToken(@PathVariable String token, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        unsubscribe.unsubscribeByToken(token);
        return Map.of();
    }
}
