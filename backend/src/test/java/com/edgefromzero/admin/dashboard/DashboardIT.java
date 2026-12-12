package com.edgefromzero.admin.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventSchemas;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * ADM-03 slice A against PostgreSQL (skipped without Docker): {@code GET /api/v1/admin/dashboard} with the sections
 * each role sees (open Reports for Moderator and Administrator only), the {@code 403} cases, and the Dead letter count per module.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class DashboardIT extends PostgresTestBase {

    private static final String URL = "/api/v1/admin/dashboard";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper objectMapper;

    private TestTokens tokens;
    private final UUID staff = UUID.randomUUID();
    private final List<String[]> plantedDeadLetters = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
    }

    @AfterEach
    void cleanUp() {
        plantedDeadLetters.forEach(row ->
                jdbc.update("DELETE FROM " + row[0] + ".event_dead_letters WHERE id = ?", UUID.fromString(row[1])));
    }

    private ResultActions call(boolean mfa, Role... roles) throws Exception {
        return mvc.perform(get(URL).header("Authorization", "Bearer " + tokens.of(staff, true, mfa, roles)));
    }

    private JsonNode body(Role role) throws Exception {
        var json = call(true, Role.MEMBER, role)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(json);
    }

    private void plantDeadLetter(String schema) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO " + schema + ".event_dead_letters (id, event_id, subscriber, event_type, envelope, error,"
                        + " status, created_at, updated_at) VALUES (?, ?, 'x.sub', 'x.y.happened', NULL, 'boom',"
                        + " 'DEAD', ?, ?)",
                id,
                UUID.randomUUID(),
                now,
                now);
        plantedDeadLetters.add(new String[] {schema, id.toString()});
    }

    private static long deadLetters(JsonNode body, String module) {
        for (var row : body.get("deadLetters")) {
            if (row.get("module").asText().equals(module)) {
                return row.get("count").asLong();
            }
        }
        throw new AssertionError("no dead-letter row for " + module);
    }

    @Test
    void readDashboard_administrator_seesEverySection() throws Exception {
        call(true, Role.MEMBER, Role.ADMIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").isString())
                .andExpect(jsonPath("$.members.total").isNumber())
                .andExpect(jsonPath("$.members.newThisWeek").isNumber())
                .andExpect(jsonPath("$.posts.published").isNumber())
                .andExpect(jsonPath("$.posts.inReview").isNumber())
                .andExpect(jsonPath("$.posts.scheduled").isNumber())
                .andExpect(jsonPath("$.posts.viewsLast7Days").isNumber())
                .andExpect(jsonPath("$.forum.threadsLast7Days").isNumber())
                .andExpect(jsonPath("$.forum.repliesLast7Days").isNumber())
                .andExpect(jsonPath("$.forum.openReports").isNumber())
                .andExpect(jsonPath("$.email.sentToday").isNumber())
                .andExpect(jsonPath("$.email.dailyLimit").isNumber())
                .andExpect(jsonPath("$.email.failed").isNumber())
                .andExpect(jsonPath("$.deadLetters.length()").value(EventSchemas.ALL.size()))
                .andExpect(jsonPath("$.deadLetters[*].module")
                        .value(org.hamcrest.Matchers.contains(EventSchemas.ALL.toArray())))
                .andExpect(jsonPath("$.backup.status").value("unknown"))
                .andExpect(jsonPath("$.backup.at").doesNotExist())
                .andExpect(jsonPath("$.restoreTest.status").value("unknown"));
    }

    @Test
    void readDashboard_author_seesTheBasicsWithoutEmailDeadLettersBackupOrOpenReports() throws Exception {
        var body = body(Role.AUTHOR);

        assertThat(body.get("members").get("total").isNumber()).isTrue();
        assertThat(body.get("posts").get("viewsLast7Days").isNumber()).isTrue();
        assertThat(body.get("forum").get("threadsLast7Days").isNumber()).isTrue();
        assertThat(body.get("forum").get("openReports").isNull()).isTrue();
        assertThat(body.get("email").isNull()).isTrue();
        assertThat(body.get("deadLetters").isNull()).isTrue();
        assertThat(body.get("backup").isNull()).isTrue();
        assertThat(body.get("restoreTest").isNull()).isTrue();
    }

    @Test
    void readDashboard_moderator_seesTheBasicsAndOpenReportsWithoutEmailDeadLettersOrBackup() throws Exception {
        var body = body(Role.MODERATOR);

        assertThat(body.get("members").get("total").isNumber()).isTrue();
        assertThat(body.get("forum").get("openReports").isNumber()).isTrue();
        assertThat(body.get("email").isNull()).isTrue();
        assertThat(body.get("deadLetters").isNull()).isTrue();
        assertThat(body.get("backup").isNull()).isTrue();
        assertThat(body.get("restoreTest").isNull()).isTrue();
    }

    @Test
    void readDashboard_member_isForbidden() throws Exception {
        call(true, Role.MEMBER).andExpect(status().isForbidden());
    }

    @Test
    void readDashboard_administratorWithoutMfa_isForbidden() throws Exception {
        call(false, Role.MEMBER, Role.ADMIN)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void readDashboard_plantedDeadLetter_raisesThatModulesCountByOne() throws Exception {
        var before = body(Role.ADMIN);
        plantDeadLetter("forum");

        var after = body(Role.ADMIN);

        assertThat(deadLetters(after, "forum")).isEqualTo(deadLetters(before, "forum") + 1);
        for (var module : EventSchemas.ALL) {
            if (!module.equals("forum")) {
                assertThat(deadLetters(after, module)).as(module).isEqualTo(deadLetters(before, module));
            }
        }
    }
}
