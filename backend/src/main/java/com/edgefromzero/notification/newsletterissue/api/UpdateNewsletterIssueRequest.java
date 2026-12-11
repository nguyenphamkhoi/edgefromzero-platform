package com.edgefromzero.notification.newsletterissue.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** The edited subject and body of a draft, with the version that was read. */
record UpdateNewsletterIssueRequest(
        @NotNull String subject,
        @NotNull String bodyHtml,
        @NotNull @PositiveOrZero Long version) {}
