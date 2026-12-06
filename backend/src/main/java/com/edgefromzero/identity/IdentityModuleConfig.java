package com.edgefromzero.identity;

import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the identity module (schema {@code identity}). */
@Configuration(proxyBeanMethods = false)
public class IdentityModuleConfig {

    public static final String SCHEMA = "identity";

    @Bean(initMethod = "migrate")
    public Flyway identityFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
