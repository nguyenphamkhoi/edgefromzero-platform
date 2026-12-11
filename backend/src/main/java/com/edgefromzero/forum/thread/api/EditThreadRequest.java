package com.edgefromzero.forum.thread.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An edit of a Thread's title and first post, with the {@code version} the editor read. */
record EditThreadRequest(
        @NotNull @Size(max = 500) String title,
        @NotNull String bodyHtml,
        @NotNull Long version) {}
