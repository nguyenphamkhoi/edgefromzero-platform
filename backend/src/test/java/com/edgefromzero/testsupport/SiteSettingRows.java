package com.edgefromzero.testsupport;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Sets site settings in integration tests of other modules (ADM-05): writes the row and evicts the cached copy, as a
 * save does after its commit. Call {@link #clear} after each test, so no other test class sees the value.
 */
public final class SiteSettingRows {

    private final JdbcTemplate jdbc;
    private final CachedSiteSettings cache;

    public SiteSettingRows(JdbcTemplate jdbc, CachedSiteSettings cache) {
        this.jdbc = jdbc;
        this.cache = cache;
    }

    /** {@code json} is the stored JSON value, for example {@code false} or {@code "\"text\""}. */
    public void set(String key, String json) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO admin.site_settings (id, created_at, updated_at, created_by, updated_by, version, key,"
                        + " value) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?::jsonb)"
                        + " ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value",
                UUID.randomUUID(),
                now,
                now,
                key,
                json);
        cache.evict();
    }

    public void clear() {
        jdbc.update("DELETE FROM admin.site_settings");
        cache.evict();
    }
}
