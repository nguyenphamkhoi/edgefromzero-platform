package com.edgefromzero.notification.newsletterissue.api;

import jakarta.validation.constraints.NotNull;

/** A new issue: a subject and a rich-text body, sanitized on save. */
record CreateNewsletterIssueRequest(
        @NotNull String subject, @NotNull String bodyHtml) {}
