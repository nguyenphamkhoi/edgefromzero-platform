package com.edgefromzero.content.sitepage.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** The whole Site page again, with the {@code version} the editor read (optimistic locking). */
public record SaveSitePageRequest(
        @NotBlank @Size(max = 100) String title,
        @NotNull @Size(max = 300_000) String bodyHtml,
        @NotNull @PositiveOrZero Long version) {}
