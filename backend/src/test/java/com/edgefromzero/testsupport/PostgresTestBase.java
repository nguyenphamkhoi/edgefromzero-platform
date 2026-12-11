package com.edgefromzero.testsupport;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base class of every integration test that needs PostgreSQL: one {@code postgres:16-alpine} container per JVM,
 * started on first use. Without Docker the tests are skipped, unless {@code -Dit.requireDocker=true} is set (CI, the work
 * machine): then they run and fail loudly.
 */
@ExtendWith(PostgresTestBase.DockerCondition.class)
public abstract class PostgresTestBase {

    private static final String REQUIRE_DOCKER = "it.requireDocker";

    private static volatile PostgreSQLContainer<?> container;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        var postgres = container();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl() + "&currentSchema=public");
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    private static PostgreSQLContainer<?> container() {
        if (container == null) {
            synchronized (PostgresTestBase.class) {
                if (container == null) {
                    // Every cached Spring context keeps its own connection pools (six Flyway datasources plus the
                    // application's); the default 100 connections run out in a full build.
                    var started = new PostgreSQLContainer<>("postgres:16-alpine")
                            .withCommand("postgres", "-c", "max_connections=500");
                    started.start(); // stopped by Testcontainers' Ryuk when the JVM ends
                    container = started;
                }
            }
        }
        return container;
    }

    public static final class DockerCondition implements ExecutionCondition {

        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            if (Boolean.getBoolean(REQUIRE_DOCKER) || dockerAvailable()) {
                return ConditionEvaluationResult.enabled("Docker is available or required");
            }
            return ConditionEvaluationResult.disabled("Docker is not available; set -Dit.requireDocker=true to fail");
        }

        private static boolean dockerAvailable() {
            try {
                return DockerClientFactory.instance().isDockerAvailable();
            } catch (RuntimeException | LinkageError e) {
                return false;
            }
        }
    }
}
