package db.migration.notification;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * NTF-07: inserts the {@code NEWSLETTER_ISSUE} template from {@code email-templates/} ({@code ON CONFLICT (code) DO
 * NOTHING}: on a fresh database the account seed has already inserted it, and an Administrator's edit survives a re-run;
 * Phase 2 plan decision 30).
 */
public class V202612111401__SeedNewsletterIssueTemplate extends BaseJavaMigration {

    private static final String INSERT = """
            INSERT INTO notification.email_templates
                (id, code, subject, body_html, body_text, variables, version, created_at, updated_at, created_by, updated_by)
            VALUES (?, ?, ?, ?, ?, ?::jsonb, 0, ?, ?, 'system', 'system')
            ON CONFLICT (code) DO NOTHING
            """;

    @Override
    public void migrate(Context context) throws Exception {
        var mapper = new ObjectMapper();
        var now = Timestamp.from(Instant.now());
        try (var statement = context.getConnection().prepareStatement(INSERT)) {
            for (var code : List.of(SeedTemplates.NEWSLETTER_ISSUE)) {
                var template = SeedTemplates.load(code);
                statement.setObject(1, Ids.newId());
                statement.setString(2, template.code());
                statement.setString(3, template.subject());
                statement.setString(4, template.bodyHtml());
                statement.setString(5, template.bodyText());
                statement.setString(6, mapper.writeValueAsString(template.variables()));
                statement.setTimestamp(7, now);
                statement.setTimestamp(8, now);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }
}
