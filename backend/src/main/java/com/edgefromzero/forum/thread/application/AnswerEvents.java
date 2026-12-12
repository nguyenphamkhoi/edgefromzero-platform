package com.edgefromzero.forum.thread.application;

import java.util.UUID;

/** The events of Accepted answers (ARCHITECTURE 6.4), published through the forum outbox. */
public final class AnswerEvents {

    public static final String ACCEPTED = "forum.answer.accepted";
    public static final int VERSION = 1;

    private AnswerEvents() {}

    /**
     * {@code forum.answer.accepted} v1, written in the transaction that changes the Accepted answer to a new Reply; never
     * when the member who accepts is the Reply's author, never for the same Reply again, never on a clear.
     * {@code replyNumber} builds the {@code #reply-<n>} link.
     */
    public record AnswerAccepted(UUID threadId, UUID replyId, int replyNumber, UUID replyAuthorId, UUID acceptedBy) {}
}
