package com.edgefromzero.notification.emailtemplate.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** The unsaved text to preview with sample values. */
public record PreviewEmailTemplateRequest(
        @NotBlank String subject,
        @NotNull String bodyHtml,
        @NotNull String bodyText) {}
