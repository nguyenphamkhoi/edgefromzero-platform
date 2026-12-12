package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.thread.domain.Thread;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code forum.threads}. */
public interface ThreadStore {

    /** The next number of {@code forum.thread_number_seq}. */
    long nextNumber();

    void insert(Thread thread, String actor);

    /**
     * Writes the title, first post, Slug and "edited" marker only when the stored version is {@code expectedVersion},
     * and raises the version by one; false when it is not.
     */
    boolean update(Thread thread, long expectedVersion, String actor);

    /** A Thread that is not deleted, whatever its status. */
    Optional<Thread> findByNumber(long number);

    /** A {@code VISIBLE} Thread that is not deleted. */
    Optional<Thread> findVisibleByNumber(long number);

    /**
     * A {@code VISIBLE} Thread that is not deleted, its row locked until the transaction ends (FRM-04: a Reply's number
     * and the reply count are taken under this lock).
     */
    Optional<Thread> lockVisibleByNumber(long number);

    /** FRM-08: a Thread that is not deleted, whatever its status, its row locked until the transaction ends. */
    Optional<Thread> lockById(UUID id);

    /**
     * FRM-08: writes the status, pin, lock and Category; the version and the "edited" marker do not move, so an open edit
     * of the first post stays valid.
     */
    void updateModeration(Thread thread, String actor);

    /** FRM-12: soft-deletes the Thread (a Report decision); false when it already was deleted. */
    boolean markDeleted(UUID id, Instant at, String actor);

    /**
     * Writes the reply count, the last activity and the accepted answer (FRM-04, FRM-07); the version and the "edited"
     * marker do not move, so an open edit of the first post stays valid.
     */
    void updateReplies(Thread thread);

    /**
     * One page of visible Threads, newest activity first. The {@code latest} list (not {@code unanswered} or {@code top})
     * puts pinned Threads first (FRM-08): {@code GLOBAL} ones, then, in one Category's list, its {@code CATEGORY} ones.
     * With {@code top}, most Reactions in the period first (FRM-06), ties by newest activity.
     */
    List<Thread> listVisible(ListFilter filter, int page, int size);

    long countVisible(ListFilter filter);

    /** Adds one view to a visible Thread with one atomic {@code UPDATE}; false when there is none with that number. */
    boolean addView(long number);

    /**
     * CMS-08: inserts a Discussion thread unless its post already has one ({@code threads_post_uq}); false when another
     * delivery created it first. A concurrent insert for the same post waits for the other transaction and then answers
     * false, so the caller reads the winner's row.
     */
    boolean insertDiscussion(Thread thread, String actor);

    /** CMS-08: the Discussion thread of a blog post, of any status and not deleted, its row locked until commit. */
    Optional<Thread> lockByPostId(UUID postId);

    /** Every Thread the member wrote, oldest first, for their data export. */
    List<ExportedThread> authoredBy(UUID authorId);

    /**
     * A list filter: {@code categoryId} null for every Category; {@code unanswered} keeps Threads without a Reply, and
     * Threads of a Q&amp;A Category without an accepted answer; {@code top} (FRM-06) orders by Reactions, null for the
     * newest activity; {@code tagId} null for any Tag, else the Threads that carry it (FRM-02).
     */
    record ListFilter(
            @Nullable UUID categoryId,
            boolean unanswered,
            @Nullable TopReactions top,
            @Nullable UUID tagId) {

        public ListFilter(@Nullable UUID categoryId, boolean unanswered) {
            this(categoryId, unanswered, null, null);
        }
    }

    /**
     * The "top" order (FRM-06): the number of Reactions a Thread's first post and its shown Replies received with
     * {@code created_at} at or after {@code since} (null for all time).
     */
    record TopReactions(@Nullable Instant since) {}

    /** A Thread in the member's data export. */
    record ExportedThread(long number, String title, String category, String bodyText, Instant createdAt) {}
}
