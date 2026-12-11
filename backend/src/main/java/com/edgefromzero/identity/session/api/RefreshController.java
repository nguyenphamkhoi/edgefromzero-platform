package com.edgefromzero.identity.session.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.session.application.RefreshSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** IDN-04: the refresh cookie for a new access token. Refusals other than reuse set no cookie, so the winning tab's stays. */
@RestController
@RequestMapping("/api/v1/auth")
class RefreshController {

    private final RefreshSession refresh;
    private final ClientIpResolver clientIps;

    RefreshController(RefreshSession refresh, ClientIpResolver clientIps) {
        this.refresh = refresh;
        this.clientIps = clientIps;
    }

    @PostMapping("/refresh")
    RefreshResponse refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String cookie,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var result = refresh.refresh(new RefreshSession.Command(cookie, clientIps.resolve(http)));
        return switch (result) {
            case RefreshSession.Rotated rotated -> {
                RefreshCookie.write(response, rotated.refreshToken());
                yield new RefreshResponse(rotated.accessToken(), rotated.expiresIn());
            }
            case RefreshSession.Invalid invalid ->
                throw new BusinessException(IdentityErrorCode.REFRESH_TOKEN_INVALID, "The refresh token is not valid.");
            case RefreshSession.Reused reused -> {
                RefreshCookie.clear(response);
                throw new BusinessException(IdentityErrorCode.TOKEN_REUSED, "Your session ended; log in again.");
            }
        };
    }
}
