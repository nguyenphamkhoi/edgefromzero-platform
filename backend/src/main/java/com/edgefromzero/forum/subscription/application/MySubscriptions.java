package com.edgefromzero.forum.subscription.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.subscription.domain.EffectiveLevel;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-10: the signed-in Member reads, sets and clears their Watch level of a visible Thread or of a Category. Own rows
 * only (the Member is the token's subject, so another Member's row is never reachable). Reading needs a signed-in account;
 * setting and clearing need {@code FORUM_PARTICIPATE}. An active Mute does not block either (watching is not posting).
 * A hidden, pending or deleted Thread answers {@code 404 THREAD_NOT_FOUND}, an unknown Category
 * {@code 404 CATEGORY_NOT_FOUND}. No audit entry (a Member's own setting).
 */
@Service
public class MySubscriptions {

    private final SubscriptionStore store;
    private final ThreadStore threads;
    private final CategoryStore categories;
    private final Clock clock;

    public MySubscriptions(SubscriptionStore store, ThreadStore threads, CategoryStore categories, Clock clock) {
        this.store = store;
        this.threads = threads;
        this.categories = categories;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SubscriptionView getMyThreadSubscription(UUID member, long number) {
        var thread = thread(number);
        return SubscriptionView.of(threadLevel(member, thread));
    }

    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public SubscriptionView setMyThreadSubscription(UUID member, long number, WatchLevel level) {
        requireLevel(level);
        var thread = thread(number);
        store.save(member, TargetType.THREAD, thread.id(), level, clock.instant());
        return new SubscriptionView(level, false);
    }

    /** Deletes the Member's Thread row, so the Thread inherits from the Category again; nothing to delete is fine. */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public void clearMyThreadSubscription(UUID member, long number) {
        var thread = thread(number);
        store.delete(member, TargetType.THREAD, thread.id());
    }

    @Transactional(readOnly = true)
    public SubscriptionView getMyCategorySubscription(UUID member, String slug) {
        var category = category(slug);
        return SubscriptionView.of(
                EffectiveLevel.ofCategory(store.levelOf(member, TargetType.CATEGORY, category.id())));
    }

    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public SubscriptionView setMyCategorySubscription(UUID member, String slug, WatchLevel level) {
        requireLevel(level);
        var category = category(slug);
        store.save(member, TargetType.CATEGORY, category.id(), level, clock.instant());
        return new SubscriptionView(level, false);
    }

    /** Deletes the Member's Category row (back to the default); nothing to delete is fine. */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public void clearMyCategorySubscription(UUID member, String slug) {
        var category = category(slug);
        store.delete(member, TargetType.CATEGORY, category.id());
    }

    private EffectiveLevel threadLevel(UUID member, Thread thread) {
        return EffectiveLevel.ofThread(
                store.levelOf(member, TargetType.THREAD, thread.id()),
                store.levelOf(member, TargetType.CATEGORY, thread.categoryId()));
    }

    private Thread thread(long number) {
        return threads.findVisibleByNumber(number)
                .orElseThrow(() -> new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found."));
    }

    /** By Slug among every Category (a handful; FRM-03's list reads them the same way). */
    private Category category(String slug) {
        return categories.findAll().stream()
                .filter(category -> category.slug().equals(slug))
                .findFirst()
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found."));
    }

    private static void requireLevel(WatchLevel level) {
        if (level == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "level is required.");
        }
    }
}
