package com.edgefromzero.identity.accountchange.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.accountchange.application.ChangePassword;
import com.edgefromzero.identity.accountchange.application.ConfirmEmailChange;
import com.edgefromzero.identity.accountchange.application.RequestEmailChange;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-07: change the password, ask for an email change, confirm it. The account is always the token's subject. */
@RestController
class AccountChangeController {

    private final ChangePassword changePassword;
    private final RequestEmailChange requestEmailChange;
    private final ConfirmEmailChange confirmEmailChange;
    private final ClientIpResolver clientIps;

    AccountChangeController(
            ChangePassword changePassword,
            RequestEmailChange requestEmailChange,
            ConfirmEmailChange confirmEmailChange,
            ClientIpResolver clientIps) {
        this.changePassword = changePassword;
        this.requestEmailChange = requestEmailChange;
        this.confirmEmailChange = confirmEmailChange;
        this.clientIps = clientIps;
    }

    @PutMapping("/api/v1/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest http) {
        changePassword.change(
                uuid(jwt.getSubject()),
                uuid(jwt.getClaimAsString("sid")),
                request.currentPassword(),
                request.newPassword(),
                clientIps.resolve(http));
    }

    @PostMapping("/api/v1/me/email-change")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestEmailChange(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EmailChangeRequest request) {
        requestEmailChange.request(uuid(jwt.getSubject()), request.newEmail(), request.currentPassword());
    }

    @PostMapping("/api/v1/auth/email-change/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmEmailChange(@Valid @RequestBody ConfirmEmailChangeRequest request, HttpServletRequest http) {
        confirmEmailChange.confirm(request.token(), clientIps.resolve(http));
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
