package com.edgefromzero.forum.reply.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * A new Reply (HTML, cleaned on write), answering the Thread or its Reply {@code replyToNumber}. FRM-14: {@code website}
 * is the honeypot a person leaves empty, {@code captchaToken} the bot check's answer (both optional).
 */
record PostReplyRequest(
        @NotNull String bodyHtml,
        @Nullable @Positive Integer replyToNumber,
        @Nullable @Size(max = 500) String website,
        @Nullable @Size(max = 4096) String captchaToken) {}
