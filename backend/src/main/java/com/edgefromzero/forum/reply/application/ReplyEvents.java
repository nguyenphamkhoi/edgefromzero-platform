package com.edgefromzero.forum.reply.application;

import java.util.List;
import java.util.UUID;

/** The events of forum Replies (ARCHITECTURE 6.4), published through the forum outbox. */
public final class ReplyEvents {

    public static final String CREATED = "forum.reply.created";
    public static final int VERSION = 1;

    private ReplyEvents() {}

    /**
     * {@code forum.reply.created} v1, written in the transaction that creates the Reply, never on an edit or a deletion.
     * {@code recipientIds} are the Thread's watchers minus the author and the Members mentioned in the Reply (FRM-10,
     * {@code RecipientPicker}; ADR 0031).
     */
    public record ReplyCreated(UUID threadId, UUID replyId, int number, UUID authorId, List<UUID> recipientIds) {}
}
