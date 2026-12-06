package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.email.application.EmailRenderer;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class)
class EmailTemplatesIT extends PostgresTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EmailRenderer renderer;

    @Test
    void seedMigration_insertsEveryAccountTemplateOnce() {
        var codes = jdbc.queryForList("SELECT code FROM notification.email_templates", String.class);

        assertThat(codes).containsExactlyInAnyOrderElementsOf(SeedTemplates.CODES);
    }

    @Test
    void seedMigration_rerunInsert_keepsAnAdministratorsEdit() {
        jdbc.update("UPDATE notification.email_templates SET subject = 'Edited' WHERE code = 'ACCOUNT_INVITATION'");

        jdbc.update("""
                INSERT INTO notification.email_templates
                    (id, code, subject, body_html, body_text, variables, created_at, updated_at, created_by, updated_by)
                VALUES (gen_random_uuid(), 'ACCOUNT_INVITATION', 's', 'h', 't', '[]'::jsonb, now(), now(), 'x', 'x')
                ON CONFLICT (code) DO NOTHING
                """);

        assertThat(jdbc.queryForObject(
                        "SELECT subject FROM notification.email_templates WHERE code = 'ACCOUNT_INVITATION'",
                        String.class))
                .isEqualTo("Edited");
        jdbc.update(
                "UPDATE notification.email_templates SET subject = 'You are invited to [[${siteName}]]' WHERE code = 'ACCOUNT_INVITATION'");
    }

    @Test
    void render_storedTemplate_returnsSubjectHtmlAndText() {
        var rendered = renderer.render(
                "ACCOUNT_INVITATION", Map.of("link", "https://example.test/invite?t=1", "expiresInDays", 7));

        assertThat(rendered.subject()).contains("invited");
        assertThat(rendered.html()).contains("https://example.test/invite?t=1");
        assertThat(rendered.text()).contains("7 days");
    }

    @Test
    void render_unknownCode_fails() {
        assertThatThrownBy(() -> renderer.render("NOPE", Map.of())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void render_missingVariable_fails() {
        assertThatThrownBy(() -> renderer.render("ACCOUNT_INVITATION", Map.of("link", "https://example.test")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
