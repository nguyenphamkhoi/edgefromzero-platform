package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.thread.domain.BotAgents;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-03: every visitor reads visible Threads, lists them (all, or one Category's) and pings a view. Hidden, pending and
 * deleted Threads are unknown here. A list page costs one page query, one count, one Category read and one
 * {@code MemberDirectory} call.
 */
@Service
public class ReadThreads {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final MemberDirectory members;
    private final AcceptedAnswerViews views;

    public ReadThreads(
            ThreadStore threads, CategoryStore categories, MemberDirectory members, AcceptedAnswerViews views) {
        this.threads = threads;
        this.categories = categories;
        this.members = members;
        this.views = views;
    }

    /**
     * {@code sort} {@code latest} (default) or {@code unanswered}; {@code top} comes with FRM-06 (reactions), so it is
     * {@code 400 VALIDATION_FAILED} until then (Phase 2 decision 46). An unknown Category Slug is
     * {@code 404 CATEGORY_NOT_FOUND}.
     */
    @Transactional(readOnly = true)
    public ThreadPage listThreads(String categorySlug, String sort, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 50.");
        }
        var unanswered =
                switch (sort == null || sort.isBlank() ? "latest" : sort) {
                    case "latest" -> false;
                    case "unanswered" -> true;
                    default -> throw invalid("sort must be latest or unanswered.");
                };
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
        var filter = new ThreadStore.ListFilter(categoryId, unanswered);
        var found = threads.listVisible(filter, page, size);
        var authors = ThreadViews.authorsOf(members, found);
        var items = found.stream()
                .map(thread -> ThreadViews.listItem(thread, all.get(thread.categoryId()), authors))
                .toList();
        return new ThreadPage(items, page, size, threads.countVisible(filter));
    }

    /**
     * A visible Thread by its number, with its Accepted answer (FRM-07); the Slug of the URL plays no part (the number is
     * the key).
     */
    @Transactional(readOnly = true)
    public ThreadView getThread(long number) {
        return getThread(number, false);
    }

    /**
     * As {@link #getThread(long)}; a caller holding {@code FORUM_MODERATE} ({@code moderator}) also reads a hidden
     * Thread, flagged {@code hidden} (FRM-08). A Thread pending approval stays unknown here.
     */
    @Transactional(readOnly = true)
    public ThreadView getThread(long number, boolean moderator) {
        var thread = (moderator
                        ? threads.findByNumber(number)
                                .filter(found -> found.activity().status() != ThreadStatus.PENDING_APPROVAL)
                        : threads.findVisibleByNumber(number))
                .orElseThrow(ReadThreads::notFound);
        var category = categories.findById(thread.categoryId()).orElseThrow();
        return views.full(thread, category);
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

    private static BusinessException notFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
