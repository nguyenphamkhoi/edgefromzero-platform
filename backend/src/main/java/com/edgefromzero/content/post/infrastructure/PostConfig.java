package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.content.post.application.PostErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of Posts (CMS-01). */
@Configuration(proxyBeanMethods = false)
class PostConfig {

    /** A Slug taken by a concurrent request is answered like a taken Slug; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean contentConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcPostStore.SLUG_CONSTRAINT, PostErrorCode.SLUG_TAKEN, "Another post holds this slug; save again.");
    }
}
