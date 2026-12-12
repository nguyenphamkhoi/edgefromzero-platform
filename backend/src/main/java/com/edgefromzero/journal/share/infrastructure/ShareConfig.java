package com.edgefromzero.journal.share.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.journal.share.application.ShareErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Shared trades (JRN-15). */
@Configuration(proxyBeanMethods = false)
class ShareConfig {

    /** A second share of one Trade that slips past the row lock is answered like the checked case. */
    @Bean
    InitializingBean journalShareConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcSharedTradeStore.SHARED_CONSTRAINT,
                ShareErrorCode.TRADE_ALREADY_SHARED,
                "This trade is already shared; unshare it first.");
    }
}
