package com.edgefromzero.forum.thread.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * The Reply to mark as the Accepted answer, by its number in the Thread. The first post is no Reply: its number 0 (or
 * any number without a Reply) answers {@code 404 REPLY_NOT_FOUND}.
 */
record AcceptAnswerRequest(@NotNull @PositiveOrZero Integer replyNumber) {}
