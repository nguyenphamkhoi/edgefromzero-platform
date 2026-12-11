package com.edgefromzero.content.post.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** The Post's {@code version} the editor read (optimistic locking): a restore is a Post edit (CMS-03). */
public record RestorePostRevisionRequest(
        @NotNull @PositiveOrZero Long version) {}
