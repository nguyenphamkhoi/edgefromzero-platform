package com.edgefromzero.identity.account.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.account.domain.CommonPasswords;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Beans of the account feature: the password policy, BCrypt hashing and the unique-constraint answers. */
@Configuration(proxyBeanMethods = false)
class AccountConfig {

    static final int BCRYPT_COST = 12;

    @Bean
    PasswordPolicy passwordPolicy() {
        return new PasswordPolicy(CommonPasswords.load());
    }

    @Bean
    PasswordHasher passwordHasher() {
        var encoder = new BCryptPasswordEncoder(BCRYPT_COST);
        return encoder::encode;
    }

    /** One BCrypt comparison; a hash or password BCrypt cannot read is a mismatch, never an error. */
    @Bean
    PasswordVerifier passwordVerifier() {
        var encoder = new BCryptPasswordEncoder(BCRYPT_COST);
        return (raw, hash) -> {
            try {
                return encoder.matches(raw, hash);
            } catch (IllegalArgumentException unreadable) {
                return false;
            }
        };
    }

    /** A handle taken by a concurrent request is answered like a taken handle; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean identityConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcAccountStore.HANDLE_CONSTRAINT, IdentityErrorCode.HANDLE_TAKEN, "This handle is taken.");
    }
}
