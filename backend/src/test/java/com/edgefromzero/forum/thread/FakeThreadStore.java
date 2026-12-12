package com.edgefromzero.forum.thread;

import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * {@code forum.threads} in memory; rows are copied in and out like a database would. Q&amp;A Categories are listed; the
 * Tags of the {@code tagId} filter come from {@link #tags}.
 */
public class FakeThreadStore implements ThreadStore {

    private final Map<Long, Thread> rows = new LinkedHashMap<>();
    private long sequence;
    /** Categories in Q&amp;A mode, for the {@code unanswered} filter. */
    public final List<UUID> qaCategories = new ArrayList<>();
    /** The Tags of each Thread, for the {@code tagId} filter; null when no test sets them. */
    public FakeTagStore tags;
    /** When set, the next update loses a concurrent edit. */
    public boolean loseNextUpdate;

    public int writes;
    /** The filter of the last page read. */
    public ListFilter lastFilter;

    public void put(Thread thread) {
        rows.put(thread.number(), copy(thread));
        sequence = Math.max(sequence, thread.number());
    }

    public Optional<Thread> row(long number) {
        return Optional.ofNullable(rows.get(number)).map(FakeThreadStore::copy);
    }

    @Override
    public long nextNumber() {
        return ++sequence;
    }

    @Override
    public void insert(Thread thread, String actor) {
        writes++;
        rows.put(thread.number(), copy(thread));
    }

    @Override
    public boolean insertDiscussion(Thread thread, String actor) {
        var postId = thread.activity().postId();
        if (rows.values().stream().anyMatch(t -> postId.equals(t.activity().postId()))) {
            return false;
        }
        insert(thread, actor);
        return true;
    }

    @Override
    public Optional<Thread> lockByPostId(UUID postId) {
        return rows.values().stream()
                .filter(t -> postId.equals(t.activity().postId()))
                .findFirst()
                .map(FakeThreadStore::copy);
    }

    @Override
    public boolean update(Thread thread, long expectedVersion, String actor) {
        var stored = rows.get(thread.number());
        if (loseNextUpdate || stored == null || stored.version() != expectedVersion) {
            loseNextUpdate = false;
            return false;
        }
        writes++;
        var copy = copy(thread);
        copy.stored();
        rows.put(thread.number(), copy);
        return true;
    }

    @Override
    public Optional<Thread> findByNumber(long number) {
        return row(number);
    }

    @Override
    public Optional<Thread> findVisibleByNumber(long number) {
        return row(number).filter(FakeThreadStore::visible);
    }

    @Override
    public Optional<Thread> lockVisibleByNumber(long number) {
        return findVisibleByNumber(number);
    }

    @Override
    public Optional<Thread> lockById(UUID id) {
        return rows.values().stream().filter(t -> t.id().equals(id)).findFirst().map(FakeThreadStore::copy);
    }

    @Override
    public boolean markDeleted(UUID id, java.time.Instant at, String actor) {
        var found = rows.values().stream().filter(t -> t.id().equals(id)).findFirst();
        found.ifPresent(t -> rows.remove(t.number()));
        return found.isPresent();
    }

    @Override
    public void updateModeration(Thread thread, String actor) {
        writes++;
        var stored = rows.get(thread.number());
        rows.put(
                thread.number(),
                new Thread(
                        stored.id(),
                        stored.number(),
                        stored.slug(),
                        thread.categoryId(),
                        stored.authorId(),
                        stored.content(),
                        thread.activity(),
                        stored.acceptedReplyId(),
                        stored.createdAt(),
                        thread.updatedAt(),
                        stored.editedAt(),
                        stored.version()));
    }

    @Override
    public void updateReplies(Thread thread) {
        writes++;
        var stored = rows.get(thread.number());
        rows.put(
                thread.number(),
                new Thread(
                        stored.id(),
                        stored.number(),
                        stored.slug(),
                        stored.categoryId(),
                        stored.authorId(),
                        stored.content(),
                        thread.activity(),
                        thread.acceptedReplyId(),
                        stored.createdAt(),
                        stored.updatedAt(),
                        stored.editedAt(),
                        stored.version()));
    }

    @Override
    public List<Thread> listVisible(ListFilter filter, int page, int size) {
        lastFilter = filter;
        return matching(filter).stream()
                .sorted(Comparator.comparing((Thread t) -> t.activity().lastReplyAt())
                        .thenComparing(Thread::number)
                        .reversed())
                .skip((long) page * size)
                .limit(size)
                .map(FakeThreadStore::copy)
                .toList();
    }

    @Override
    public long countVisible(ListFilter filter) {
        return matching(filter).size();
    }

    @Override
    public boolean addView(long number) {
        var stored = rows.get(number);
        if (stored == null || !visible(stored)) {
            return false;
        }
        var a = stored.activity();
        var activity = new Thread.Activity(
                a.status(), a.pinned(), a.locked(), a.replyCount(), a.lastReplyAt(), a.viewCount() + 1, a.postId());
        rows.put(number, with(stored, activity));
        return true;
    }

    @Override
    public List<ExportedThread> authoredBy(UUID authorId) {
        return rows.values().stream()
                .filter(t -> authorId.equals(t.authorId()))
                .map(t -> new ExportedThread(
                        t.number(), t.content().title(), "category", t.content().bodyText(), t.createdAt()))
                .toList();
    }

    private List<Thread> matching(ListFilter filter) {
        Predicate<Thread> inCategory =
                t -> filter.categoryId() == null || filter.categoryId().equals(t.categoryId());
        Predicate<Thread> tagged = t -> filter.tagId() == null
                || (tags != null
                        && tags.threadTags.getOrDefault(t.id(), Set.of()).contains(filter.tagId()));
        Predicate<Thread> unanswered = t -> !filter.unanswered()
                || t.activity().replyCount() == 0
                || (qaCategories.contains(t.categoryId()) && !t.solved());
        return rows.values().stream()
                .filter(FakeThreadStore::visible)
                .filter(inCategory)
                .filter(tagged)
                .filter(unanswered)
                .toList();
    }

    private static boolean visible(Thread thread) {
        return thread.activity().status() == ThreadStatus.VISIBLE;
    }

    /** A copy of {@code thread} with other activity, as a later feature's write would leave it. */
    public static Thread with(Thread t, Thread.Activity activity) {
        return new Thread(
                t.id(),
                t.number(),
                t.slug(),
                t.categoryId(),
                t.authorId(),
                t.content(),
                activity,
                t.acceptedReplyId(),
                t.createdAt(),
                t.updatedAt(),
                t.editedAt(),
                t.version());
    }

    private static Thread copy(Thread t) {
        return with(t, t.activity());
    }
}
