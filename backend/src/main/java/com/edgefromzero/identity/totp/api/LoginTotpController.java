package com.edgefromzero.identity.totp.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.login.api.LoginResponse;
import com.edgefromzero.identity.session.api.RefreshCookie;
import com.edgefromzero.identity.totp.application.LoginTotp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-09: the second step of a login. Tokens are never cached; the refresh token travels only in its cookie. */
@RestController
@RequestMapping("/api/v1/auth/login")
class LoginTotpController {

    private final LoginTotp loginTotp;
    private final ClientIpResolver clientIps;

    LoginTotpController(LoginTotp loginTotp, ClientIpResolver clientIps) {
        this.loginTotp = loginTotp;
        this.clientIps = clientIps;
    }

    @PostMapping("/totp")
    LoginResponse loginWithTotp(
            @Valid @RequestBody LoginTotpRequest request, HttpServletRequest http, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var session = loginTotp.login(
                request.mfaTicket(), request.code(), http.getHeader(HttpHeaders.USER_AGENT), clientIps.resolve(http));
        RefreshCookie.write(response, session.refreshToken());
        return LoginResponse.tokens(session.accessToken(), session.expiresIn());
    }
}
