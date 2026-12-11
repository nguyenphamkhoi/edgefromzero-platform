package com.edgefromzero.forum.thread.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * An edit of a Thread's title and first post, with the {@code version} the editor read. {@code tagIds} (FRM-02, at most
 * 3) replaces the Thread's Tags when sent; absent keeps them.
 */
record EditThreadRequest(
        @NotNull @Size(max = 500) String title,
        @NotNull String bodyHtml,
        @NotNull Long version,
        @Nullable @Size(max = 3) List<UUID> tagIds) {}
