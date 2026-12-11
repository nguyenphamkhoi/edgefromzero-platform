package com.edgefromzero.notification.emailtemplate.application;

import com.edgefromzero.notification.email.domain.EmailTemplate;
import java.time.Instant;
import java.util.List;

/** One row of {@code notification.email_templates} as the template editor reads it (NTF-08). */
public record StoredTemplate(
        String code,
        String subject,
        String bodyHtml,
        String bodyText,
        List<String> variables,
        long version,
        Instant updatedAt) {

    public StoredTemplate {
        variables = List.copyOf(variables);
    }

    public EmailTemplate template() {
        return new EmailTemplate(code, subject, bodyHtml, bodyText, variables);
    }
}
