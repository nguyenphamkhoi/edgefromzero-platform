package com.edgefromzero.forum.reply.api;

import jakarta.validation.constraints.NotNull;

/** An edit of a Reply's body, with the {@code version} the editor read. */
record EditReplyRequest(@NotNull String bodyHtml, @NotNull Long version) {}
