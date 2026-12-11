package com.edgefromzero.forum.reply.application;

import com.edgefromzero.forum.reaction.application.ReactionsView;
import com.edgefromzero.forum.thread.application.ThreadAuthor;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Reply as shown: its {@code id} is the target of a Report (FRM-12); {@code replyToNumber} is null when it answers
 * the Thread; {@code author} is null for a deleted account. A deleted Reply keeps its number, the answered number and
 * its creation, with {@code deleted} true and no body, author, "edited" marker or Reactions. {@code version} goes back
 * with an edit. {@code hidden} is true only in a Moderator's read of a hidden Reply (FRM-08); {@code reactions}
 * (FRM-06) have {@code mine} empty for a guest. {@code pending} is true only in the author's read of their Reply that
 * waits for a Moderator's approval (FRM-14).
 */
public record ReplyView(
        UUID id,
        int number,
        @Nullable Integer replyToNumber,
        @Nullable ThreadAuthor author,
        @Nullable String bodyHtml,
        Instant createdAt,
        @Nullable Instant editedAt,
        boolean deleted,
        long version,
        boolean hidden,
        ReactionsView reactions,
        boolean pending) {}
