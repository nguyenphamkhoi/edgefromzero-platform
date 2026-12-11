package com.edgefromzero.forum.thread.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** A new Thread: its Category, title (10–120 characters, plain text) and first post (HTML, cleaned on write). */
record StartThreadRequest(
        @NotNull UUID categoryId,
        @NotNull @Size(max = 500) String title,
        @NotNull String bodyHtml) {}
