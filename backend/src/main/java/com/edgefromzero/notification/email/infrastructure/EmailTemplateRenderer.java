package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailRenderer;
import com.edgefromzero.notification.email.application.UnsavedTemplateRenderer;
import com.edgefromzero.notification.email.domain.EmailTemplate;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * NTF-03: renders the template stored under a code in {@code notification.email_templates}; NTF-08: renders an unsaved
 * one for the editor's preview.
 */
@Component
class EmailTemplateRenderer implements EmailRenderer, UnsavedTemplateRenderer {

    private static final TypeReference<List<String>> NAMES = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final TemplateRendering rendering;

    EmailTemplateRenderer(
            JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            @Value("${platform.site-name:EdgeFromZero}") String siteName,
            @Value("${platform.public-url:${APP_PUBLIC_URL:http://localhost:5183}}") String siteUrl) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.rendering = new TemplateRendering(siteName, siteUrl);
    }

    @Override
    public RenderedEmail render(String templateCode, Map<String, Object> variables) {
        return rendering.render(find(templateCode), variables);
    }

    @Override
    public RenderedEmail renderUnsaved(EmailTemplate template, Map<String, Object> variables) {
        return rendering.render(template, variables);
    }

    private EmailTemplate find(String code) {
        var found = jdbc.query(
                "SELECT subject, body_html, body_text, variables::text FROM notification.email_templates WHERE code = ?",
                (rs, row) -> new EmailTemplate(
                        code, rs.getString(1), rs.getString(2), rs.getString(3), names(rs.getString(4))),
                code);
        if (found.isEmpty()) {
            throw new IllegalStateException("No email template with code " + code);
        }
        return found.get(0);
    }

    private List<String> names(String json) {
        try {
            return objectMapper.readValue(json, NAMES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable variable list of an email template", e);
        }
    }
}
