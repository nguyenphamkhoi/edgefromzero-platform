package com.edgefromzero.common.db;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/**
 * Builds the Flyway of one module: its own schema (created when missing), its own migration folder and its own history
 * table {@code <module>.flyway_schema_history}. Each {@code <Module>ModuleConfig} exposes the result as a bean with
 * {@code initMethod = "migrate"}; Boot's single Flyway stays off ({@code spring.flyway.enabled=false}).
 */
public final class ModuleFlyway {

    private ModuleFlyway() {}

    public static Flyway create(DataSource dataSource, String module) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(module)
                .createSchemas(true)
                .defaultSchema(module)
                .locations("classpath:db/migration/" + module)
                .table("flyway_schema_history")
                .load();
    }
}
