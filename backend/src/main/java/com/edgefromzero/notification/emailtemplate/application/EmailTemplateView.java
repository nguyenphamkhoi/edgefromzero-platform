package com.edgefromzero.notification.emailtemplate.application;

import java.util.List;

/** A template opened in the editor, with the {@code version} a save sends back (optimistic locking). */
public record EmailTemplateView(
        String code, String subject, String bodyHtml, String bodyText, List<String> variables, long version) {

    static EmailTemplateView of(StoredTemplate stored) {
        return new EmailTemplateView(
                stored.code(),
                stored.subject(),
                stored.bodyHtml(),
                stored.bodyText(),
                stored.variables(),
                stored.version());
    }
}
