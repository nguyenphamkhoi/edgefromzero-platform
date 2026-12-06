package com.edgefromzero.notification.email.domain;

import java.util.List;

/** The subject, HTML body and text body of one kind of email, with the variables it may use. */
public record EmailTemplate(String code, String subject, String bodyHtml, String bodyText, List<String> variables) {

    /** Variables every template may use besides its own list. */
    public static final List<String> ALWAYS_AVAILABLE = List.of("siteName", "siteUrl");

    public EmailTemplate {
        variables = List.copyOf(variables);
    }
}
