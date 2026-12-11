package com.edgefromzero.forum.reply.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.lang.Nullable;

/** A new Reply (HTML, cleaned on write), answering the Thread or its Reply {@code replyToNumber}. */
record PostReplyRequest(
        @NotNull String bodyHtml, @Nullable @Positive Integer replyToNumber) {}
