package com.edgefromzero.notification;

import com.edgefromzero.common.db.ModuleFlyway;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway history and settings of the notification module (schema {@code notification}). */
@Configuration(proxyBeanMethods = false)
public class NotificationModuleConfig {

    public static final String SCHEMA = "notification";

    @Bean(initMethod = "migrate")
    public Flyway notificationFlyway(DataSource dataSource) {
        return ModuleFlyway.create(dataSource, SCHEMA);
    }
}
