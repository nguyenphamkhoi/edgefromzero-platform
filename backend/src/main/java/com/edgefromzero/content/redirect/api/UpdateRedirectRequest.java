package com.edgefromzero.content.redirect.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The new target of a Redirect, a Post path {@code /posts/<slug>/}. */
public record UpdateRedirectRequest(
        @NotBlank @Size(max = 100) String toPath) {}
