package com.edgefromzero.forum.thread.domain;

import com.edgefromzero.forum.history.domain.EditHistoryRule;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A forum Thread: its title and first post, written by a Member (or by the system, {@code authorId} null). The number is
 * the key of its URL; the Slug follows the title. The author edits within 24 hours of creation (inclusive), a holder of
 * {@code FORUM_MODERATE} always (Phase 2 decision 36). Replies (FRM-04), pins and locks (FRM-08) and the accepted answer
 * (FRM-07) change the other fields through their own methods.
 */
public final class Thread {

    /** How long the author may edit after creation. */
    public static final Duration EDIT_WINDOW = Duration.ofHours(24);

    /** Who edits: the author, or a moderator editing another member's (or a system) Thread. */
    public enum EditRight {
        AUTHOR,
        MODERATOR
    }

    /**
     * The fields later features own, as stored: status, pin, lock, reply count, last activity, views and the blog post
     * of a Discussion thread ({@code postId}, null otherwise).
     */
    public record Activity(
            ThreadStatus status,
            Pinned pinned,
            boolean locked,
            int replyCount,
            Instant lastReplyAt,
            long viewCount,
            UUID postId) {

        public Activity {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(pinned, "pinned");
            Objects.requireNonNull(lastReplyAt, "lastReplyAt");
        }
    }

    private final UUID id;
    private final long number;
    private UUID categoryId;
    private final UUID authorId;
    private final Instant createdAt;
    private Activity activity;
    private String slug;
    private ThreadContent content;
    private UUID acceptedReplyId;
    private Instant updatedAt;
    private Instant editedAt;
    private long version;

    public Thread(
            UUID id,
            long number,
            String slug,
            UUID categoryId,
            UUID authorId,
            ThreadContent content,
            Activity activity,
            UUID acceptedReplyId,
            Instant createdAt,
            Instant updatedAt,
            Instant editedAt,
            long version) {
        this.id = id;
        this.number = number;
        this.slug = slug;
        this.categoryId = categoryId;
        this.authorId = authorId;
        this.content = content;
        this.activity = activity;
        this.acceptedReplyId = acceptedReplyId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.editedAt = editedAt;
        this.version = version;
    }

    /** A new visible Thread by a Member; its last activity is its creation until the first Reply. */
    public static Thread start(
            UUID id, long number, UUID categoryId, UUID authorId, ThreadContent content, Instant now) {
        var activity = new Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, 0, now, 0, null);
        return new Thread(id, number, content.slug(), categoryId, authorId, content, activity, null, now, now, null, 0);
    }

    /**
     * CMS-08: the Discussion thread of blog post {@code postId}, a visible system Thread ({@code authorId} null) in the
     * "Blog discussions" Category.
     */
    public static Thread startDiscussion(
            UUID id, long number, UUID categoryId, UUID postId, ThreadContent content, Instant now) {
        Objects.requireNonNull(postId, "postId");
        var activity = new Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, 0, now, 0, postId);
        return new Thread(id, number, content.slug(), categoryId, null, content, activity, null, now, now, null, 0);
    }

    /**
     * FRM-14: a new Thread waits for a Moderator ({@code PENDING_APPROVAL}) instead of showing; only a Thread not stored
     * yet ({@code VISIBLE}, version 0) can be held.
     */
    public void holdForApproval() {
        if (activity.status() != ThreadStatus.VISIBLE || version != 0) {
            throw new IllegalStateException("Only a new Thread can wait for approval.");
        }
        moderated(ThreadStatus.PENDING_APPROVAL, activity.pinned(), activity.locked(), updatedAt);
    }

    /** FRM-14: true while the Thread waits for a Moderator's approval. */
    public boolean pending() {
        return activity.status() == ThreadStatus.PENDING_APPROVAL;
    }

    /**
     * Who {@code memberId} edits as: a moderator always, the author while {@code now <= createdAt + 24 h}
     * ({@link EditWindowClosedException} after); empty for anyone else, who must not learn the Thread is theirs to see.
     */
    public Optional<EditRight> editRight(UUID memberId, boolean moderator, Instant now) {
        var author = memberId.equals(authorId);
        if (moderator) {
            return Optional.of(author ? EditRight.AUTHOR : EditRight.MODERATOR);
        }
        if (!author) {
            return Optional.empty();
        }
        if (now.isAfter(createdAt.plus(EDIT_WINDOW))) {
            throw new EditWindowClosedException();
        }
        return Optional.of(EditRight.AUTHOR);
    }

    /**
     * Replaces the title and first post; the Slug follows the title. An edit later than five minutes after creation also
     * sets the "edited" marker and answers true: the replaced version must be kept as a revision (FRM-09). An edit that
     * changes nothing moves nothing and answers false.
     */
    public boolean edit(ThreadContent next, Instant now) {
        if (content.equals(next)) {
            return false;
        }
        content = next;
        slug = next.slug();
        updatedAt = now;
        if (!EditHistoryRule.keepsRevision(createdAt, now)) {
            return false;
        }
        editedAt = now;
        return true;
    }

    /**
     * CMS-08: the system rewrites the first post (a Discussion thread's link to its post after a slug change). Unlike
     * {@link #edit}, the title, the Slug and the "edited" marker stay; the stored version still moves, so an open edit
     * of the old text is refused.
     */
    public void rewriteFirstPost(String bodyHtml, String bodyText, Instant now) {
        content = new ThreadContent(content.title(), bodyHtml, bodyText);
        updatedAt = now;
    }

    /**
     * Marks {@code replyId} as the Accepted answer, replacing an earlier one (FRM-07); true when the accepted answer
     * changed, false when it already was this Reply. The caller checks that the Reply is a shown Reply of this Thread.
     */
    public boolean acceptAnswer(UUID replyId) {
        Objects.requireNonNull(replyId, "replyId");
        if (replyId.equals(acceptedReplyId)) {
            return false;
        }
        acceptedReplyId = replyId;
        return true;
    }

    /** Forgets the accepted answer, whichever it is (FRM-07); true when one was set. */
    public boolean clearAcceptedAnswer() {
        if (acceptedReplyId == null) {
            return false;
        }
        acceptedReplyId = null;
        return true;
    }

    /**
     * Forgets the accepted answer when it is {@code replyId} (the Reply was deleted or hidden: FRM-07, FRM-08, decision
     * 46); true when it was.
     */
    public boolean clearAcceptedAnswer(UUID replyId) {
        if (acceptedReplyId == null || !acceptedReplyId.equals(replyId)) {
            return false;
        }
        acceptedReplyId = null;
        return true;
    }

    /**
     * The Replies changed (FRM-04): {@code replyCount} Replies are neither deleted nor hidden, and the last activity is
     * {@code lastReplyAt}. Neither the version nor the "edited" marker moves.
     */
    public void repliesChanged(int replyCount, Instant lastReplyAt) {
        activity = new Activity(
                activity.status(),
                activity.pinned(),
                activity.locked(),
                replyCount,
                lastReplyAt,
                activity.viewCount(),
                activity.postId());
    }

    /** FRM-08: pins the Thread at {@code scope} ({@code NONE} unpins it); false when it already was. */
    public boolean pin(Pinned scope, Instant now) {
        Objects.requireNonNull(scope, "scope");
        if (activity.pinned() == scope) {
            return false;
        }
        moderated(activity.status(), scope, activity.locked(), now);
        return true;
    }

    /** FRM-08: locks or unlocks the Thread; false when it already was. */
    public boolean lock(boolean locked, Instant now) {
        if (activity.locked() == locked) {
            return false;
        }
        moderated(activity.status(), activity.pinned(), locked, now);
        return true;
    }

    /** FRM-08: moves the Thread to {@code target}; false when it already is there. */
    public boolean moveTo(UUID target, Instant now) {
        Objects.requireNonNull(target, "target");
        if (categoryId.equals(target)) {
            return false;
        }
        categoryId = target;
        updatedAt = now;
        return true;
    }

    /** FRM-08: a {@code VISIBLE} Thread becomes {@code HIDDEN}; false for any other status. */
    public boolean hide(Instant now) {
        if (activity.status() != ThreadStatus.VISIBLE) {
            return false;
        }
        moderated(ThreadStatus.HIDDEN, activity.pinned(), activity.locked(), now);
        return true;
    }

    /** FRM-08: a {@code HIDDEN} Thread becomes {@code VISIBLE} again; false for any other status. */
    public boolean restore(Instant now) {
        if (activity.status() != ThreadStatus.HIDDEN) {
            return false;
        }
        moderated(ThreadStatus.VISIBLE, activity.pinned(), activity.locked(), now);
        return true;
    }

    /** True while the Thread is a Discussion thread of a blog post (CMS-08). */
    public boolean discussion() {
        return activity.postId() != null;
    }

    private void moderated(ThreadStatus status, Pinned pinned, boolean locked, Instant now) {
        activity = new Activity(
                status,
                pinned,
                locked,
                activity.replyCount(),
                activity.lastReplyAt(),
                activity.viewCount(),
                activity.postId());
        updatedAt = now;
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    public UUID id() {
        return id;
    }

    public long number() {
        return number;
    }

    public String slug() {
        return slug;
    }

    public UUID categoryId() {
        return categoryId;
    }

    /** Null for a system Thread (a Discussion thread). */
    public UUID authorId() {
        return authorId;
    }

    public ThreadContent content() {
        return content;
    }

    public Activity activity() {
        return activity;
    }

    /** Null while no Reply is accepted. */
    public UUID acceptedReplyId() {
        return acceptedReplyId;
    }

    /** Solved: an accepted answer is set. */
    public boolean solved() {
        return acceptedReplyId != null;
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

    public long version() {
        return version;
    }
}
