package com.edgefromzero.notification.emailtemplate.application;

import java.time.Instant;
import java.util.List;

/** A template in the editor's list: {@code edited} is true when the subject or a body differs from its seed file. */
public record EmailTemplateListItem(
        String code, String subject, List<String> variables, boolean edited, Instant updatedAt) {}
