package com.edgefromzero.forum.reply.domain;

import com.edgefromzero.forum.history.domain.EditHistoryRule;
import com.edgefromzero.forum.thread.domain.EditWindowClosedException;
import com.edgefromzero.forum.thread.domain.Thread;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A Reply in a Thread, numbered per Thread from 1, answering the Thread ({@code replyToId} null) or another Reply of the
 * same Thread. The author edits within 24 hours of creation (inclusive), a holder of {@code FORUM_MODERATE} always (Phase
 * 2 decision 36); only the author deletes it. A deletion is soft: the number, the answered Reply and the creation stay,
 * the body goes, and a deleted Reply cannot change again.
 */
public final class Reply {

    /** Who edits: the author, or a moderator editing another member's Reply. */
    public enum EditRight {
        AUTHOR,
        MODERATOR
    }

    private final UUID id;
    private final UUID threadId;
    private final int number;
    private final UUID authorId;
    private final UUID replyToId;
    private final Integer replyToNumber;
    private ReplyStatus status;
    private final Instant createdAt;
    private ReplyBody body;
    private Instant updatedAt;
    private Instant editedAt;
    private Instant deletedAt;
    private long version;

    public Reply(
            UUID id,
            UUID threadId,
            int number,
            UUID authorId,
            UUID replyToId,
            Integer replyToNumber,
            ReplyBody body,
            ReplyStatus status,
            Instant createdAt,
            Instant updatedAt,
            Instant editedAt,
            Instant deletedAt,
            long version) {
        this.id = Objects.requireNonNull(id, "id");
        this.threadId = Objects.requireNonNull(threadId, "threadId");
        this.number = number;
        this.authorId = Objects.requireNonNull(authorId, "authorId");
        this.replyToId = replyToId;
        this.replyToNumber = replyToNumber;
        this.body = deletedAt == null ? Objects.requireNonNull(body, "body") : null;
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.editedAt = editedAt;
        this.deletedAt = deletedAt;
        this.version = version;
    }

    /** A new visible Reply by a Member; {@code replyTo} is the answered Reply, null for the Thread. */
    public static Reply post(
            UUID id, UUID threadId, int number, UUID authorId, Reply replyTo, ReplyBody body, Instant now) {
        if (replyTo != null && (!replyTo.threadId.equals(threadId) || !replyTo.answerable())) {
            throw new IllegalArgumentException("A Reply answers a visible Reply of its own Thread.");
        }
        return new Reply(
                id,
                threadId,
                number,
                authorId,
                replyTo == null ? null : replyTo.id,
                replyTo == null ? null : replyTo.number,
                body,
                ReplyStatus.VISIBLE,
                now,
                now,
                null,
                null,
                0);
    }

    /**
     * FRM-14: a new Reply waits for a Moderator ({@code PENDING_APPROVAL}) instead of showing; only a Reply not stored
     * yet ({@code VISIBLE}, version 0) can be held.
     */
    public void holdForApproval() {
        if (status != ReplyStatus.VISIBLE || deletedAt != null || version != 0) {
            throw new IllegalStateException("Only a new Reply can wait for approval.");
        }
        status = ReplyStatus.PENDING_APPROVAL;
    }

    /** FRM-14: true while the Reply waits for a Moderator's approval. */
    public boolean pending() {
        return status == ReplyStatus.PENDING_APPROVAL;
    }

    /** A Reply another Reply may answer: visible and not deleted. */
    public boolean answerable() {
        return status == ReplyStatus.VISIBLE && deletedAt == null;
    }

    /**
     * Who {@code memberId} edits as: a moderator always, the author while {@code now <= createdAt + 24 h}
     * ({@link EditWindowClosedException} after); empty for anyone else and for a deleted Reply, which must stay unknown.
     */
    public Optional<EditRight> editRight(UUID memberId, boolean moderator, Instant now) {
        if (deleted()) {
            return Optional.empty();
        }
        var author = memberId.equals(authorId);
        if (moderator) {
            return Optional.of(author ? EditRight.AUTHOR : EditRight.MODERATOR);
        }
        if (!author) {
            return Optional.empty();
        }
        if (now.isAfter(createdAt.plus(Thread.EDIT_WINDOW))) {
            throw new EditWindowClosedException();
        }
        return Optional.of(EditRight.AUTHOR);
    }

    /**
     * Replaces the body. An edit later than five minutes after creation also sets the "edited" marker and answers true:
     * the replaced body must be kept as a revision (FRM-09). An edit that changes nothing moves nothing and answers false.
     */
    public boolean edit(ReplyBody next, Instant now) {
        if (deleted()) {
            throw new IllegalStateException("A deleted Reply cannot be edited.");
        }
        if (body.equals(Objects.requireNonNull(next, "next"))) {
            return false;
        }
        body = next;
        updatedAt = now;
        if (!EditHistoryRule.keepsRevision(createdAt, now)) {
            return false;
        }
        editedAt = now;
        return true;
    }

    /** The author deletes their Reply: false for anyone else and for a Reply already deleted. */
    public boolean deleteBy(UUID memberId, Instant now) {
        if (deleted() || !memberId.equals(authorId)) {
            return false;
        }
        body = null;
        deletedAt = now;
        updatedAt = now;
        return true;
    }

    /** FRM-12: a Moderator deletes the Reply (a Report decision), whatever its status; false when already deleted. */
    public boolean deleteByModerator(Instant now) {
        if (deleted()) {
            return false;
        }
        body = null;
        deletedAt = now;
        updatedAt = now;
        return true;
    }

    /** FRM-08: a {@code VISIBLE} Reply that is not deleted becomes {@code HIDDEN}; false otherwise. */
    public boolean hide(Instant now) {
        if (!answerable()) {
            return false;
        }
        status = ReplyStatus.HIDDEN;
        updatedAt = now;
        return true;
    }

    /** FRM-08: a {@code HIDDEN} Reply becomes {@code VISIBLE} again; false for any other status. */
    public boolean restore(Instant now) {
        if (status != ReplyStatus.HIDDEN) {
            return false;
        }
        status = ReplyStatus.VISIBLE;
        updatedAt = now;
        return true;
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    public UUID id() {
        return id;
    }

    public UUID threadId() {
        return threadId;
    }

    public int number() {
        return number;
    }

    public UUID authorId() {
        return authorId;
    }

    /** Null when the Reply answers the Thread. */
    public UUID replyToId() {
        return replyToId;
    }

    /** The number of the answered Reply, null when it answers the Thread. */
    public Integer replyToNumber() {
        return replyToNumber;
    }

    /** Null once deleted. */
    public ReplyBody body() {
        return body;
    }

    public ReplyStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /** Null until the first edit. */
    public Instant editedAt() {
        return editedAt;
    }

    /** Null while not deleted. */
    public Instant deletedAt() {
        return deletedAt;
    }

    public boolean deleted() {
        return deletedAt != null;
    }

    public long version() {
        return version;
    }
}
