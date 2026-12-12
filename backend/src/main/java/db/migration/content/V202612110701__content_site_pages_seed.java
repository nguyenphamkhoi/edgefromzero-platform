package db.migration.content;

import com.edgefromzero.common.id.Ids;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Locale;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * CMS-18: the three Site pages with clearly marked placeholder text until the owner writes them (WAITING_ON_USER W15).
 * {@code ON CONFLICT (slug) DO NOTHING}, so an Administrator's text survives a re-run. The body is plain {@code <p>}
 * markup that the sanitizer's POST policy keeps as it is.
 */
public class V202612110701__content_site_pages_seed extends BaseJavaMigration {

    private static final String INSERT = """
            INSERT INTO content.site_pages
                (id, created_at, updated_at, created_by, updated_by, version, slug, title, body_html)
            VALUES (?, ?, ?, 'system', 'system', 0, ?, ?, ?)
            ON CONFLICT (slug) DO NOTHING
            """;

    private static final String[][] PAGES = {
        {"about", "About"},
        {"privacy", "Privacy policy"},
        {"terms", "Terms"},
    };

    @Override
    public void migrate(Context context) throws Exception {
        var now = Timestamp.from(Instant.now());
        try (var statement = context.getConnection().prepareStatement(INSERT)) {
            for (var page : PAGES) {
                statement.setObject(1, Ids.newId());
                statement.setTimestamp(2, now);
                statement.setTimestamp(3, now);
                statement.setString(4, page[0]);
                statement.setString(5, page[1]);
                statement.setString(
                        6,
                        "<p>Placeholder: the " + page[1].toLowerCase(Locale.ROOT)
                                + " text is not written yet. An Administrator replaces it in the admin area.</p>");
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }
}
