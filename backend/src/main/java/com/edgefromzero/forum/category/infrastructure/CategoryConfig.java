package com.edgefromzero.forum.category.infrastructure;

import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of forum Categories (FRM-01). */
@Configuration(proxyBeanMethods = false)
class CategoryConfig {

    /** A Slug taken by a concurrent request is answered like a taken Slug; the safety net of the JDBC adapter. */
    @Bean
    InitializingBean forumCategoryConstraintErrors(UniqueConstraintErrors errors) {
        return () -> errors.register(
                JdbcCategoryStore.SLUG_CONSTRAINT,
                CategoryErrorCode.CATEGORY_SLUG_TAKEN,
                "Another category holds this slug.");
    }
}
