package com.edgefromzero.journal.setup.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Setups (JRN-04). */
@Configuration(proxyBeanMethods = false)
class SetupConfig {

    /** A name taken by a concurrent request is answered like a taken name; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean journalSetupConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcSetupStore.NAME_CONSTRAINT,
                SetupErrorCode.SETUP_NAME_TAKEN,
                "You already have a setup with this name.");
    }
}
