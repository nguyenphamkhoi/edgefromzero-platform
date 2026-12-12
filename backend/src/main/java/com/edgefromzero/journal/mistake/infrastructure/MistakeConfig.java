package com.edgefromzero.journal.mistake.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.journal.mistake.application.MistakeErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the Mistake taxonomy (JRN-09). */
@Configuration(proxyBeanMethods = false)
class MistakeConfig {

    /** A name taken by a concurrent request is answered like a taken name; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean journalMistakeConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcMistakeStore.NAME_CONSTRAINT,
                MistakeErrorCode.MISTAKE_NAME_TAKEN,
                "You already have a mistake with this name.");
    }
}
