package com.edgefromzero.identity.account.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.account.application.RegisterAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** IDN-01: a guest registers. The answer is {@code 202} and empty, whether or not the address has an account. */
@RestController
@RequestMapping("/api/v1/auth")
class RegisterController {

    private final RegisterAccount registerAccount;
    private final ClientIpResolver clientIps;

    RegisterController(RegisterAccount registerAccount, ClientIpResolver clientIps) {
        this.registerAccount = registerAccount;
        this.clientIps = clientIps;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        registerAccount.register(request.toCommand(), clientIps.resolve(http));
    }
}
