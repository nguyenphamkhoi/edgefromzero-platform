package com.edgefromzero.content.redirect.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.content.redirect.application.RedirectErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Redirects (CMS-06). */
@Configuration(proxyBeanMethods = false)
class RedirectConfig {

    /** A Redirect from the same path written by a concurrent request is answered like an existing one. */
    @Bean
    InitializingBean redirectConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcRedirectStore.FROM_CONSTRAINT,
                RedirectErrorCode.REDIRECT_EXISTS,
                "A redirect from this address exists; delete it first.");
    }
}
