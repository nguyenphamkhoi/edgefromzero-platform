package com.edgefromzero.notification.emailtemplate.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * The whole template text again, with the {@code version} the editor read (optimistic locking). Lengths and the
 * allowlist are checked by {@code TemplateCheck}, so a too long text is {@code 400 TEMPLATE_INVALID}.
 */
public record SaveEmailTemplateRequest(
        @NotBlank String subject,
        @NotNull String bodyHtml,
        @NotNull String bodyText,
        @NotNull @PositiveOrZero Long version) {}
