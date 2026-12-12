package com.edgefromzero.forum.report.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.forum.report.application.ReportErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of forum Reports (FRM-12). */
@Configuration(proxyBeanMethods = false)
class ReportConfig {

    /** A second open Report of the same reporter and target is answered by name; the JDBC adapter's safety net. */
    @Bean
    InitializingBean forumReportConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcReportStore.OPEN_CONSTRAINT,
                ReportErrorCode.REPORT_ALREADY_OPEN,
                "You already reported this; a Moderator will look at it.");
    }
}
