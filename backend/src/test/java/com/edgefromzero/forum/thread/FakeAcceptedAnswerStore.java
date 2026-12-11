package com.edgefromzero.forum.thread;

import com.edgefromzero.forum.thread.application.AcceptedAnswerStore;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The Replies an Accepted answer reads, in memory. */
public class FakeAcceptedAnswerStore implements AcceptedAnswerStore {

    private final Map<UUID, AnswerReply> rows = new LinkedHashMap<>();

    /** A shown Reply of {@code threadId}. */
    public AnswerReply add(UUID threadId, int number, UUID authorId, Instant createdAt) {
        var reply = new AnswerReply(
                UUID.randomUUID(), threadId, number, authorId, "<p>Answer " + number + "</p>", createdAt, true);
        rows.put(reply.id(), reply);
        return reply;
    }

    /** The Reply, no longer shown (deleted or hidden). */
    public void hide(UUID replyId) {
        var r = rows.get(replyId);
        rows.put(replyId, new AnswerReply(r.id(), r.threadId(), r.number(), r.authorId(), null, r.createdAt(), false));
    }

    @Override
    public Optional<AnswerReply> findByNumber(UUID threadId, int number) {
        return rows.values().stream()
                .filter(r -> r.threadId().equals(threadId) && r.number() == number)
                .findFirst();
    }

    @Override
    public Optional<AnswerReply> findById(UUID replyId) {
        return Optional.ofNullable(rows.get(replyId));
    }
}
