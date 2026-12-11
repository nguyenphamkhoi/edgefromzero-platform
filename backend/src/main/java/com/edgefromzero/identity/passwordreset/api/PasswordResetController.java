package com.edgefromzero.identity.passwordreset.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.passwordreset.application.ForgotPassword;
import com.edgefromzero.identity.passwordreset.application.SetPassword;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-06: ask for a reset link (always {@code 202}), reset the password with it, accept an invitation. */
@RestController
@RequestMapping("/api/v1/auth")
class PasswordResetController {

    private final ForgotPassword forgotPassword;
    private final SetPassword setPassword;
    private final ClientIpResolver clientIps;

    PasswordResetController(ForgotPassword forgotPassword, SetPassword setPassword, ClientIpResolver clientIps) {
        this.forgotPassword = forgotPassword;
        this.setPassword = setPassword;
        this.clientIps = clientIps;
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody ForgotPasswordRequest request) {
        forgotPassword.forgot(request.email());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
        setPassword.reset(request.token(), request.newPassword(), clientIps.resolve(http));
    }

    @PostMapping("/invitation/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@Valid @RequestBody AcceptInvitationRequest request, HttpServletRequest http) {
        setPassword.acceptInvitation(request.token(), request.password(), clientIps.resolve(http));
    }
}
