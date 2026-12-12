package com.edgefromzero.admin;

import com.edgefromzero.admin.facade.SiteProperties;
import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the admin module (schema {@code admin}); binds {@code platform.site}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SiteProperties.class)
public class AdminModuleConfig {

    public static final String SCHEMA = "admin";

    @Bean(initMethod = "migrate")
    public Flyway adminFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
