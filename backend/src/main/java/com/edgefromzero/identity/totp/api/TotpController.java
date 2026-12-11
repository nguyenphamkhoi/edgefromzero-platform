package com.edgefromzero.identity.totp.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.totp.application.TwoFactor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-09: the signed-in member's own two-factor settings. The account is always the token's subject. */
@RestController
@RequestMapping("/api/v1/me/totp")
class TotpController {

    private final TwoFactor twoFactor;
    private final ClientIpResolver clientIps;

    TotpController(TwoFactor twoFactor, ClientIpResolver clientIps) {
        this.twoFactor = twoFactor;
        this.clientIps = clientIps;
    }

    @GetMapping
    TotpStatusResponse status(@AuthenticationPrincipal Jwt jwt) {
        var status = twoFactor.status(subject(jwt));
        return new TotpStatusResponse(status.enabled(), status.confirmedAt(), status.recoveryCodesLeft());
    }

    @PostMapping("/setup")
    SetupResponse setup(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody(required = false) SetupRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var sessionId = jwt.getClaimAsString("sid");
        var setup = twoFactor.setup(
                subject(jwt),
                sessionId == null ? null : UUID.fromString(sessionId),
                request == null ? null : request.password());
        return new SetupResponse(setup.secret(), setup.otpauthUrl());
    }

    @PostMapping("/confirm")
    RecoveryCodesResponse confirm(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CodeRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var sessionId = jwt.getClaimAsString("sid");
        return new RecoveryCodesResponse(twoFactor.confirm(
                subject(jwt),
                sessionId == null ? null : UUID.fromString(sessionId),
                request.code(),
                clientIps.resolve(http)));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disable(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CodeRequest request, HttpServletRequest http) {
        twoFactor.disable(subject(jwt), request.code(), clientIps.resolve(http));
    }

    private static UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
