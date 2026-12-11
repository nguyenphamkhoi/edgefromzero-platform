package com.edgefromzero.notification.emailtemplate.infrastructure;

import com.edgefromzero.notification.emailtemplate.application.EmailTemplateStore;
import com.edgefromzero.notification.emailtemplate.application.StoredTemplate;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link EmailTemplateStore} with plain SQL; the variable list is read-only (only the code fills it). */
@Repository
class JdbcEmailTemplateStore implements EmailTemplateStore {

    private static final TypeReference<List<String>> NAMES = new TypeReference<>() {};
    private static final String COLUMNS =
            "code, subject, body_html, body_text, variables::text AS variables, version, updated_at";

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcEmailTemplateStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<StoredTemplate> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM notification.email_templates ORDER BY code", this::row);
    }

    @Override
    public Optional<StoredTemplate> find(String code) {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM notification.email_templates WHERE code = ?", this::row, code)
                .stream()
                .findFirst();
    }

    @Override
    public boolean update(
            String code, String subject, String bodyHtml, String bodyText, long version, String actor, Instant now) {
        return jdbc.update(
                        "UPDATE notification.email_templates SET subject = ?, body_html = ?, body_text = ?,"
                                + " version = version + 1, updated_at = ?, updated_by = ? WHERE code = ? AND version = ?",
                        subject,
                        bodyHtml,
                        bodyText,
                        Timestamp.from(now),
                        actor,
                        code,
                        version)
                == 1;
    }

    private StoredTemplate row(ResultSet rs, int n) throws SQLException {
        return new StoredTemplate(
                rs.getString("code"),
                rs.getString("subject"),
                rs.getString("body_html"),
                rs.getString("body_text"),
                names(rs.getString("variables")),
                rs.getLong("version"),
                rs.getTimestamp("updated_at").toInstant());
    }

    private List<String> names(String json) {
        try {
            return objectMapper.readValue(json, NAMES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable variable list of an email template", e);
        }
    }
}
