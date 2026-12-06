package com.edgefromzero.content;

import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the content module (schema {@code content}). */
@Configuration(proxyBeanMethods = false)
public class ContentModuleConfig {

    public static final String SCHEMA = "content";

    @Bean(initMethod = "migrate")
    public Flyway contentFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
