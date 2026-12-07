package com.edgefromzero.identity.login.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.login.application.Login;
import com.edgefromzero.identity.session.api.RefreshCookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-03: email and password. Tokens are never cached; the refresh token travels only in its cookie. */
@RestController
@RequestMapping("/api/v1/auth")
class LoginController {

    private final Login login;
    private final ClientIpResolver clientIps;

    LoginController(Login login, ClientIpResolver clientIps) {
        this.login = login;
        this.clientIps = clientIps;
    }

    @PostMapping("/login")
    LoginResponse login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest http, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var result = login.login(new Login.Command(
                request.email(), request.password(), http.getHeader(HttpHeaders.USER_AGENT), clientIps.resolve(http)));
        return switch (result) {
            case Login.Authenticated authenticated -> {
                var session = authenticated.session();
                RefreshCookie.write(response, session.refreshToken());
                yield LoginResponse.tokens(session.accessToken(), session.expiresIn());
            }
            case Login.MfaRequired required -> LoginResponse.mfa(required.ticket());
        };
    }
}
