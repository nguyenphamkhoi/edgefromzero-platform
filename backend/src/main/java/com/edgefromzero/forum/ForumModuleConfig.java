package com.edgefromzero.forum;

import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the forum module (schema {@code forum}). */
@Configuration(proxyBeanMethods = false)
public class ForumModuleConfig {

    public static final String SCHEMA = "forum";

    @Bean(initMethod = "migrate")
    public Flyway forumFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
