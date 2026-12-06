package com.edgefromzero.common.lock;

import com.edgefromzero.common.event.EventSchemas;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;

/**
 * ShedLock over one lock table per schema: the first segment of the lock name ({@code forum} of
 * {@code forum.outbox-relay}) selects {@code <schema>.shedlock}. Time comes from the database, so instances with
 * different clocks agree.
 */
public class SchemaLockProvider implements LockProvider {

    private final Map<String, LockProvider> bySchema = new LinkedHashMap<>();

    public SchemaLockProvider(DataSource dataSource) {
        for (var schema : EventSchemas.ALL) {
            bySchema.put(
                    schema,
                    new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                            .withJdbcTemplate(new org.springframework.jdbc.core.JdbcTemplate(dataSource))
                            .withTableName(schema + ".shedlock")
                            .usingDbTime()
                            .build()));
        }
    }

    @Override
    public Optional<SimpleLock> lock(LockConfiguration lockConfiguration) {
        var name = lockConfiguration.getName();
        var dot = name.indexOf('.');
        var schema = dot < 0 ? name : name.substring(0, dot);
        var provider = bySchema.get(schema);
        if (provider == null) {
            throw new IllegalArgumentException("A lock name starts with a module schema: " + name);
        }
        return provider.lock(lockConfiguration);
    }
}
