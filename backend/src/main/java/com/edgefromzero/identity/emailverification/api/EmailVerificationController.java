package com.edgefromzero.identity.emailverification.api;

import com.edgefromzero.identity.emailverification.application.ResendVerification;
import com.edgefromzero.identity.emailverification.application.VerifyEmail;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-02: verify an address with the emailed token, or ask for a new link (always {@code 202}). */
@RestController
@RequestMapping("/api/v1/auth/verify-email")
class EmailVerificationController {

    private final VerifyEmail verifyEmail;
    private final ResendVerification resendVerification;

    EmailVerificationController(VerifyEmail verifyEmail, ResendVerification resendVerification) {
        this.verifyEmail = verifyEmail;
        this.resendVerification = resendVerification;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@Valid @RequestBody VerifyEmailRequest request) {
        verifyEmail.verify(request.token());
    }

    @PostMapping("/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resend(@Valid @RequestBody ResendVerificationRequest request) {
        resendVerification.resend(request.email());
    }
}
