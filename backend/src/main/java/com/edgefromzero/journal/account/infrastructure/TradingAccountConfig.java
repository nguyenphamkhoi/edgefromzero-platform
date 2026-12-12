package com.edgefromzero.journal.account.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.journal.account.application.AccountErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Trading accounts (JRN-01). */
@Configuration(proxyBeanMethods = false)
class TradingAccountConfig {

    /** A name taken by a concurrent request is answered like a taken name; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean journalAccountConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcTradingAccountStore.NAME_CONSTRAINT,
                AccountErrorCode.ACCOUNT_NAME_TAKEN,
                "Another of your accounts has this name.");
    }
}
