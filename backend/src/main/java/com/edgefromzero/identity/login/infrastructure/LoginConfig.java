package com.edgefromzero.identity.login.infrastructure;

import com.edgefromzero.identity.login.application.MfaRequirement;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Beans of the login feature. */
@Configuration(proxyBeanMethods = false)
class LoginConfig {

    /** No account has TOTP until IDN-09 adds its tables; that feature replaces this bean with the real check. */
    @Bean
    MfaRequirement mfaRequirement() {
        return userId -> false;
    }
}
