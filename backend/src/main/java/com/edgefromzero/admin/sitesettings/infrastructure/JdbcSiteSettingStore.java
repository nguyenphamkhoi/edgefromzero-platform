package com.edgefromzero.admin.sitesettings.infrastructure;

import com.edgefromzero.admin.sitesettings.application.SiteSettingStore;
import com.edgefromzero.common.id.Ids;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSiteSettingStore implements SiteSettingStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcSiteSettingStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<StoredSetting> findAll() {
        return jdbc.query(
                "SELECT key, value::text AS value, updated_at FROM admin.site_settings ORDER BY key",
                (rs, row) -> new StoredSetting(
                        rs.getString("key"),
                        json(rs.getString("value")),
                        rs.getTimestamp("updated_at").toInstant()));
    }

    @Override
    public void lockForWrite() {
        jdbc.execute("LOCK TABLE admin.site_settings IN SHARE ROW EXCLUSIVE MODE");
    }

    @Override
    public void upsert(String key, JsonNode value, Instant at, String actor) {
        var time = Timestamp.from(at);
        jdbc.update(
                "INSERT INTO admin.site_settings (id, created_at, updated_at, created_by, updated_by, version, key, value)"
                        + " VALUES (?, ?, ?, ?, ?, 0, ?, ?::jsonb)"
                        + " ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = EXCLUDED.updated_at,"
                        + " updated_by = EXCLUDED.updated_by, version = admin.site_settings.version + 1",
                Ids.newId(),
                time,
                time,
                actor,
                actor,
                key,
                value.toString());
    }

    @Override
    public void delete(String key) {
        jdbc.update("DELETE FROM admin.site_settings WHERE key = ?", key);
    }

    /** An unreadable value is a missing one: the read falls back to the default and logs the key. */
    private JsonNode json(String text) {
        try {
            return objectMapper.readTree(text);
        } catch (JsonProcessingException e) {
            return MissingNode.getInstance();
        }
    }
}
