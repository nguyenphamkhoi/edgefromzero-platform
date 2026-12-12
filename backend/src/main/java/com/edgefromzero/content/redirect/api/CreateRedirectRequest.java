package com.edgefromzero.content.redirect.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A new Redirect between two Post paths {@code /posts/<slug>/}. */
public record CreateRedirectRequest(
        @NotBlank @Size(max = 100) String fromPath,
        @NotBlank @Size(max = 100) String toPath) {}
