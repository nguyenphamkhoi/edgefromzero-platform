package com.edgefromzero.forum.reply;

import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code forum.replies} in memory; rows are copied in and out like a database would. */
public class FakeReplyStore implements ReplyStore {

    private final List<Reply> rows = new ArrayList<>();
    /** When set, the next update loses a concurrent edit. */
    public boolean loseNextUpdate;

    public void put(Reply reply) {
        rows.removeIf(r -> r.id().equals(reply.id()));
        rows.add(copy(reply, reply.status()));
    }

    /** A stored copy of {@code reply} with another status, as FRM-08's hide would leave it. */
    public void setStatus(Reply reply, ReplyStatus status) {
        rows.removeIf(r -> r.id().equals(reply.id()));
        rows.add(copy(reply, status));
    }

    public Optional<Reply> row(UUID threadId, int number) {
        return findByNumber(threadId, number);
    }

    @Override
    public int nextNumber(UUID threadId) {
        return rows.stream()
                        .filter(r -> r.threadId().equals(threadId))
                        .mapToInt(Reply::number)
                        .max()
                        .orElse(0)
                + 1;
    }

    @Override
    public void insert(Reply reply, String actor) {
        put(reply);
    }

    @Override
    public boolean update(Reply reply, long expectedVersion, String actor) {
        var stored = findByNumber(reply.threadId(), reply.number()).orElse(null);
        if (loseNextUpdate || stored == null || stored.deleted() || stored.version() != expectedVersion) {
            loseNextUpdate = false;
            return false;
        }
        var copy = copy(reply, stored.status());
        copy.stored();
        put(copy);
        return true;
    }

    @Override
    public boolean markDeleted(Reply reply, String actor) {
        var stored = findByNumber(reply.threadId(), reply.number()).orElse(null);
        if (stored == null || stored.deleted()) {
            return false;
        }
        var copy = copy(reply, stored.status());
        copy.stored();
        put(copy);
        return true;
    }

    @Override
    public Optional<Reply> findByNumber(UUID threadId, int number) {
        return rows.stream()
                .filter(r -> r.threadId().equals(threadId) && r.number() == number)
                .findFirst()
                .map(r -> copy(r, r.status()));
    }

    @Override
    public Optional<Reply> findById(UUID id) {
        return rows.stream().filter(r -> r.id().equals(id)).findFirst().map(r -> copy(r, r.status()));
    }

    @Override
    public void updateStatus(Reply reply, String actor) {
        put(reply);
    }

    @Override
    public List<Reply> listWithHidden(UUID threadId, int page, int size) {
        return withHidden(threadId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(r -> copy(r, r.status()))
                .toList();
    }

    @Override
    public long countWithHidden(UUID threadId) {
        return withHidden(threadId).size();
    }

    @Override
    public int countShown(UUID threadId) {
        return (int) visible(threadId).stream().filter(r -> !r.deleted()).count();
    }

    @Override
    public List<Reply> listVisible(UUID threadId, int page, int size) {
        return visible(threadId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(r -> copy(r, r.status()))
                .toList();
    }

    @Override
    public long countVisible(UUID threadId) {
        return visible(threadId).size();
    }

    @Override
    public List<Reply> listShownTo(UUID threadId, boolean moderator, UUID viewerId, int page, int size) {
        return shownTo(threadId, moderator, viewerId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(r -> copy(r, r.status()))
                .toList();
    }

    @Override
    public long countShownTo(UUID threadId, boolean moderator, UUID viewerId) {
        return shownTo(threadId, moderator, viewerId).size();
    }

    private List<Reply> shownTo(UUID threadId, boolean moderator, UUID viewerId) {
        return rows.stream()
                .filter(r -> r.threadId().equals(threadId))
                .filter(r -> r.status() == ReplyStatus.VISIBLE
                        || (moderator && r.status() == ReplyStatus.HIDDEN)
                        || (r.status() == ReplyStatus.PENDING_APPROVAL
                                && r.authorId().equals(viewerId)))
                .sorted(Comparator.comparingInt(Reply::number))
                .toList();
    }

    @Override
    public List<ExportedReply> authoredBy(UUID authorId) {
        return rows.stream()
                .filter(r -> r.authorId().equals(authorId) && !r.deleted())
                .map(r -> new ExportedReply(1, r.number(), r.body().text(), r.createdAt()))
                .toList();
    }

    private List<Reply> withHidden(UUID threadId) {
        return rows.stream()
                .filter(r -> r.threadId().equals(threadId)
                        && (r.status() == ReplyStatus.VISIBLE || r.status() == ReplyStatus.HIDDEN))
                .sorted(Comparator.comparingInt(Reply::number))
                .toList();
    }

    private List<Reply> visible(UUID threadId) {
        return rows.stream()
                .filter(r -> r.threadId().equals(threadId) && r.status() == ReplyStatus.VISIBLE)
                .sorted(Comparator.comparingInt(Reply::number))
                .toList();
    }

    private static Reply copy(Reply r, ReplyStatus status) {
        return new Reply(
                r.id(),
                r.threadId(),
                r.number(),
                r.authorId(),
                r.replyToId(),
                r.replyToNumber(),
                r.body(),
                status,
                r.createdAt(),
                r.updatedAt(),
                r.editedAt(),
                r.deletedAt(),
                r.version());
    }
}
