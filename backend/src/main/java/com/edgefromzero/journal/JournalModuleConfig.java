package com.edgefromzero.journal;

import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the journal module (schema {@code journal}). */
@Configuration(proxyBeanMethods = false)
public class JournalModuleConfig {

    public static final String SCHEMA = "journal";

    @Bean(initMethod = "migrate")
    public Flyway journalFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
