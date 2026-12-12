package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.domain.BotAgents;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-03: every visitor reads visible Threads, lists them (all, or one Category's) and pings a view. Hidden, pending and
 * deleted Threads are unknown here. A list page costs one page query, one count, one Category read, one
 * {@code MemberDirectory} call and one query for the Tags of the page (FRM-02); a Thread page adds the first post's
 * Reactions (FRM-06) and its Tags; for a signed-in viewer a list
 * page adds one grouped Read-state query and a Thread page one first-Unread query (FRM-15).
 */
@Service
public class ReadThreads {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final MemberDirectory members;
    private final AcceptedAnswerViews views;
    private final Clock clock;
    private final ThreadTags tags;
    private final ReadTracking reads;

    public ReadThreads(
            ThreadStore threads,
            CategoryStore categories,
            MemberDirectory members,
            AcceptedAnswerViews views,
            Clock clock,
            ThreadTags tags,
            ReadTracking reads) {
        this.threads = threads;
        this.categories = categories;
        this.members = members;
        this.views = views;
        this.clock = clock;
        this.tags = tags;
        this.reads = reads;
    }

    /**
     * {@code sort} {@code latest} (default), {@code unanswered} or {@code top} (FRM-06): most Reactions received in the
     * {@code period} first, {@code week} (default, the last 7 days), {@code month} (30 days), {@code year} (365 days) or
     * {@code all}, measured by the Reaction's time against the {@code Clock}. An unknown sort or period is
     * {@code 400 VALIDATION_FAILED}; an unknown Category Slug is {@code 404 CATEGORY_NOT_FOUND}. {@code tagSlug} keeps
     * the Threads that carry the Tag, with the Category filter and the sort (FRM-02); an unknown Tag Slug is
     * {@code 404 TAG_NOT_FOUND}. A signed-in {@code viewerId} gets each item's Read state (FRM-15); a guest none.
     */
    @Transactional(readOnly = true)
    public ThreadPage listThreads(
            @Nullable String categorySlug,
            @Nullable String tagSlug,
            @Nullable String sort,
            @Nullable String period,
            int page,
            int size,
            @Nullable UUID viewerId) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 50.");
        }
        var since = topSince(period);
        var order = sort == null || sort.isBlank() ? "latest" : sort;
        var unanswered = order.equals("unanswered");
        if (!unanswered && !order.equals("latest") && !order.equals("top")) {
            throw invalid("sort must be latest, unanswered or top.");
        }
        var all = categories.findAll().stream().collect(Collectors.toMap(Category::id, Function.identity()));
        UUID categoryId = null;
        if (categorySlug != null && !categorySlug.isBlank()) {
            categoryId = all.values().stream()
                    .filter(category -> category.slug().equals(categorySlug))
                    .findFirst()
                    .map(Category::id)
                    .orElseThrow(
                            () -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found."));
        }
        var tagId = tagSlug == null || tagSlug.isBlank() ? null : tags.idOfSlug(tagSlug);
        var filter = new ThreadStore.ListFilter(
                categoryId, unanswered, order.equals("top") ? new ThreadStore.TopReactions(since) : null, tagId);
        var found = threads.listVisible(filter, page, size);
        var authors = ThreadViews.authorsOf(members, found);
        var ids = found.stream().map(Thread::id).toList();
        var threadTags = tags.of(ids);
        var readStates = reads.readStatesOf(viewerId, ids);
        var items = found.stream()
                .map(thread -> ThreadViews.listItem(
                        thread, all.get(thread.categoryId()), authors, threadTags, readStates.get(thread.id())))
                .toList();
        return new ThreadPage(items, page, size, threads.countVisible(filter));
    }

    /**
     * A visible Thread by its number, with its Accepted answer (FRM-07) and the first post's Reactions (FRM-06); the
     * Slug of the URL plays no part (the number is the key). {@code viewerId} (null for a guest) fills the {@code mine}
     * of the Reactions; a signed-in {@code viewerId} also gets their first Unread Reply (FRM-15).
     */
    @Transactional(readOnly = true)
    public ThreadView getThread(long number, @Nullable UUID viewerId) {
        return getThread(number, viewerId, false);
    }

    /**
     * As {@link #getThread(long, UUID)}; a caller holding {@code FORUM_MODERATE} ({@code moderator}) also reads a hidden
     * Thread, flagged {@code hidden} (FRM-08). The signed-in {@code viewerId} also reads their own Thread that waits for
     * approval, flagged {@code pending} (FRM-14); everyone else, Moderators included, gets {@code 404 THREAD_NOT_FOUND}
     * for it.
     */
    @Transactional(readOnly = true)
    public ThreadView getThread(long number, @Nullable UUID viewerId, boolean moderator) {
        var thread = (moderator
                        ? threads.findByNumber(number)
                                .filter(found -> found.activity().status() != ThreadStatus.PENDING_APPROVAL)
                        : threads.findVisibleByNumber(number))
                .or(() -> ownPending(threads, number, viewerId))
                .orElseThrow(ReadThreads::notFound);
        var category = categories.findById(thread.categoryId()).orElseThrow();
        return views.full(thread, category, viewerId, reads.firstUnreadOf(viewerId, thread.id()));
    }

    /** The start of the "top" period (FRM-06), null for {@code all}; checked for every sort. */
    private Instant topSince(@Nullable String period) {
        var days =
                switch (period == null || period.isBlank() ? "week" : period) {
                    case "week" -> 7;
                    case "month" -> 30;
                    case "year" -> 365;
                    case "all" -> 0;
                    default -> throw invalid("period must be week, month, year or all.");
                };
        return days == 0 ? null : clock.instant().minus(Duration.ofDays(days));
    }

    /**
     * One page load adds one view with an atomic {@code UPDATE}; a bot adds nothing and no de-duplication is made
     * (decision 37). An unknown or hidden Thread is {@code 404 THREAD_NOT_FOUND}, for bots too.
     */
    @Transactional
    public void pingThreadView(long number, String userAgent) {
        if (BotAgents.isBot(userAgent)) {
            threads.findVisibleByNumber(number).orElseThrow(ReadThreads::notFound);
            return;
        }
        if (!threads.addView(number)) {
            throw notFound();
        }
    }

    /** FRM-14: the viewer's own Thread that waits for approval; empty for anyone else (and for a visitor). */
    public static Optional<Thread> ownPending(ThreadStore threads, long number, @Nullable UUID viewerId) {
        if (viewerId == null) {
            return Optional.empty();
        }
        return threads.findByNumber(number).filter(found -> found.pending() && viewerId.equals(found.authorId()));
    }

    private static BusinessException notFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
