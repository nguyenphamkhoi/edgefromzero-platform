package com.edgefromzero.forum.tag.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.forum.tag.application.TagErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of forum Tags (FRM-02). */
@Configuration(proxyBeanMethods = false)
class TagConfig {

    /** A Slug taken by a concurrent request is answered like a taken Slug; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean forumTagConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcTagStore.SLUG_CONSTRAINT, TagErrorCode.TAG_SLUG_TAKEN, "Another tag already has this name.");
    }
}
