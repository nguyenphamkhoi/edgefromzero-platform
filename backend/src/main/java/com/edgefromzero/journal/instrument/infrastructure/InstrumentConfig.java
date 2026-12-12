package com.edgefromzero.journal.instrument.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.journal.instrument.application.InstrumentErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Instruments (JRN-01). */
@Configuration(proxyBeanMethods = false)
class InstrumentConfig {

    /** A symbol taken by a concurrent request is answered like a taken symbol; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean journalInstrumentConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcInstrumentStore.SYMBOL_CONSTRAINT,
                InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN,
                "Another of your instruments has this symbol.");
    }
}
