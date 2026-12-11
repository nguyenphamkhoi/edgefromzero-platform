package com.edgefromzero.content.redirect.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** The new Slug of a published Post, with the {@code version} the Administrator read (optimistic locking). */
public record ChangePostSlugRequest(
        @NotNull @Size(min = 1, max = 80) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*")
        String newSlug,

        @NotNull @PositiveOrZero Long version) {}
