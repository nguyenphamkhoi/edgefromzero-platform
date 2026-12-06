package com.edgefromzero.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(properties = "management.server.port=")
class ModuleFlywayIT extends PostgresTestBase {

    private static final List<String> MODULES =
            List.of("identity", "content", "forum", "journal", "notification", "admin");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void startup_createsOneFlywayHistoryPerModuleSchema() {
        for (var module : MODULES) {
            var applied = jdbc.queryForList(
                    "SELECT script FROM " + module + ".flyway_schema_history WHERE success ORDER BY installed_rank",
                    String.class);

            assertThat(applied).contains("V202612070010__" + module + "_baseline.sql");
        }
    }

    @Test
    void startup_leavesPublicWithoutAnyTable() {
        var tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);

        assertThat(tables).isEmpty();
    }

    @Test
    void connection_hasPublicSearchPath() {
        var searchPath = jdbc.queryForObject("SHOW search_path", String.class);

        assertThat(searchPath).isEqualTo("public");
    }
}
