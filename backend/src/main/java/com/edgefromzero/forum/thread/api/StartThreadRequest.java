package com.edgefromzero.forum.thread.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A new Thread: its Category, title (10–120 characters, plain text), first post (HTML, cleaned on write) and up to 3
 * Tags (FRM-02; absent or empty for none). FRM-14: {@code website} is the honeypot a person leaves empty,
 * {@code captchaToken} the bot check's answer (both optional).
 */
record StartThreadRequest(
        @NotNull UUID categoryId,
        @NotNull @Size(max = 500) String title,
        @NotNull String bodyHtml,
        @Nullable @Size(max = 3) List<UUID> tagIds,
        @Nullable @Size(max = 500) String website,
        @Nullable @Size(max = 4096) String captchaToken) {}
