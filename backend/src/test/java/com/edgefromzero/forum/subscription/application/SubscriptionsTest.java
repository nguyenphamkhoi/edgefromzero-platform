package com.edgefromzero.forum.subscription.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** FRM-10's application services over in-memory stores: watch, Auto-watch, the recipients, the Member's own levels. */
class SubscriptionsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T09:00:00Z");

    private FakeSubscriptionStore store;
    private FakeThreadStore threads;
    private FakeCategoryStore categories;
    private Subscriptions subscriptions;
    private RecipientPicker picker;
    private MySubscriptions mine;
    private ForumSettings settings;
    private Category category;
    private Thread thread;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        store = new FakeSubscriptionStore();
        threads = new FakeThreadStore();
        categories = new FakeCategoryStore();
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        subscriptions = new Subscriptions(store, clock);
        picker = new RecipientPicker(store);
        mine = new MySubscriptions(store, threads, categories, clock);
        settings = new ForumSettings(store, clock);
        category = Category.create(
                UUID.randomUUID(),
                "strategy",
                CategoryDetails.of("Strategy", null, 0, "#aabbcc", "EVERYONE", false),
                NOW);
        categories.put(category);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
        thread = Thread.start(
                UUID.randomUUID(),
                7,
                category.id(),
                ada,
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                NOW);
        threads.put(thread);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private static List<UUID> sorted(UUID... ids) {
        return Stream.of(ids).sorted().toList();
    }

    // --- Subscriptions.watch (the hand-over to CMS-08) and Auto-watch

    @Test
    void watch_noRow_writesWatchingOnce() {
        assertThat(subscriptions.watch(bob, thread.id())).isTrue();
        assertThat(subscriptions.watch(bob, thread.id())).isFalse();

        assertThat(store.levelOf(bob, TargetType.THREAD, thread.id())).contains(WatchLevel.WATCHING);
    }

    @Test
    void watch_explicitNormalOrMuted_isKept() {
        store.save(bob, TargetType.THREAD, thread.id(), WatchLevel.MUTED, NOW);
        store.save(ada, TargetType.THREAD, thread.id(), WatchLevel.NORMAL, NOW);

        assertThat(subscriptions.watch(bob, thread.id())).isFalse();
        assertThat(subscriptions.watch(ada, thread.id())).isFalse();

        assertThat(store.levelOf(bob, TargetType.THREAD, thread.id())).contains(WatchLevel.MUTED);
        assertThat(store.levelOf(ada, TargetType.THREAD, thread.id())).contains(WatchLevel.NORMAL);
    }

    @Test
    void watch_missingIds_isAProgrammingError() {
        assertThatThrownBy(() -> subscriptions.watch(null, thread.id())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> subscriptions.watch(bob, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void autoWatch_onByDefault_offWhenTheMemberTurnedItOff() {
        store.saveAutoWatch(bob, false, NOW);

        assertThat(subscriptions.autoWatch(ada, thread.id())).isTrue();
        assertThat(subscriptions.autoWatch(bob, thread.id())).isFalse();

        assertThat(store.levelOf(bob, TargetType.THREAD, thread.id())).isEmpty();
    }

    // --- RecipientPicker

    @Test
    void recipientsOf_watchersMinusAuthorMutedNormalAndMentioned_eachOnceSorted() {
        var carl = UUID.randomUUID();
        var dana = UUID.randomUUID();
        var erin = UUID.randomUUID();
        var fay = UUID.randomUUID();
        var gus = UUID.randomUUID();
        store.save(ada, TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        store.save(bob, TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        store.save(carl, TargetType.CATEGORY, category.id(), WatchLevel.WATCHING, NOW);
        store.save(dana, TargetType.CATEGORY, category.id(), WatchLevel.WATCHING, NOW);
        store.save(dana, TargetType.THREAD, thread.id(), WatchLevel.NORMAL, NOW);
        store.save(erin, TargetType.THREAD, thread.id(), WatchLevel.MUTED, NOW);
        store.save(fay, TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        store.save(fay, TargetType.CATEGORY, category.id(), WatchLevel.WATCHING, NOW);
        store.save(gus, TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);

        assertThat(picker.recipientsOf(thread.id(), category.id(), bob, Set.of()))
                .containsExactlyElementsOf(sorted(ada, carl, fay, gus));
        assertThat(picker.recipientsOf(thread.id(), category.id(), bob, Set.of(gus, carl)))
                .containsExactlyElementsOf(sorted(ada, fay));
    }

    @Test
    void recipientsOf_noWatchers_isEmpty() {
        assertThat(picker.recipientsOf(thread.id(), category.id(), bob, Set.of()))
                .isEmpty();
    }

    // --- MySubscriptions: threads

    @Test
    void threadSubscription_setGetClear_followsTheEffectiveLevel() {
        assertThat(mine.getMyThreadSubscription(bob, 7)).isEqualTo(new SubscriptionView(WatchLevel.NORMAL, true));
        mine.setMyCategorySubscription(bob, "strategy", WatchLevel.WATCHING);
        assertThat(mine.getMyThreadSubscription(bob, 7)).isEqualTo(new SubscriptionView(WatchLevel.WATCHING, true));

        assertThat(mine.setMyThreadSubscription(bob, 7, WatchLevel.NORMAL))
                .isEqualTo(new SubscriptionView(WatchLevel.NORMAL, false));
        assertThat(mine.getMyThreadSubscription(bob, 7)).isEqualTo(new SubscriptionView(WatchLevel.NORMAL, false));

        mine.clearMyThreadSubscription(bob, 7);
        mine.clearMyThreadSubscription(bob, 7);
        assertThat(mine.getMyThreadSubscription(bob, 7)).isEqualTo(new SubscriptionView(WatchLevel.WATCHING, true));
        assertThat(mine.getMyThreadSubscription(ada, 7)).isEqualTo(new SubscriptionView(WatchLevel.NORMAL, true));
    }

    @Test
    void threadSubscription_unknownOrHiddenThread_isThreadNotFound() {
        assertCode(() -> mine.getMyThreadSubscription(bob, 99), ThreadErrorCode.THREAD_NOT_FOUND);
        var a = thread.activity();
        threads.put(FakeThreadStore.with(
                thread,
                new Thread.Activity(
                        ThreadStatus.HIDDEN,
                        Pinned.NONE,
                        false,
                        a.replyCount(),
                        a.lastReplyAt(),
                        a.viewCount(),
                        a.postId())));

        assertCode(() -> mine.getMyThreadSubscription(bob, 7), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> mine.setMyThreadSubscription(bob, 7, WatchLevel.WATCHING), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> mine.clearMyThreadSubscription(bob, 7), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void setSubscription_missingLevel_isValidationFailed() {
        assertCode(() -> mine.setMyThreadSubscription(bob, 7, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> mine.setMyCategorySubscription(bob, "strategy", null), CommonErrorCode.VALIDATION_FAILED);
    }

    // --- MySubscriptions: categories

    @Test
    void categorySubscription_setGetClear() {
        assertThat(mine.getMyCategorySubscription(bob, "strategy"))
                .isEqualTo(new SubscriptionView(WatchLevel.NORMAL, true));
        assertThat(mine.setMyCategorySubscription(bob, "strategy", WatchLevel.MUTED))
                .isEqualTo(new SubscriptionView(WatchLevel.MUTED, false));
        assertThat(mine.getMyCategorySubscription(bob, "strategy"))
                .isEqualTo(new SubscriptionView(WatchLevel.MUTED, false));

        mine.clearMyCategorySubscription(bob, "strategy");

        assertThat(mine.getMyCategorySubscription(bob, "strategy"))
                .isEqualTo(new SubscriptionView(WatchLevel.NORMAL, true));
    }

    @Test
    void categorySubscription_unknownSlug_isCategoryNotFound() {
        assertCode(() -> mine.getMyCategorySubscription(bob, "nope"), CategoryErrorCode.CATEGORY_NOT_FOUND);
        assertCode(
                () -> mine.setMyCategorySubscription(bob, "nope", WatchLevel.WATCHING),
                CategoryErrorCode.CATEGORY_NOT_FOUND);
        assertCode(() -> mine.clearMyCategorySubscription(bob, "nope"), CategoryErrorCode.CATEGORY_NOT_FOUND);
    }

    // --- ForumSettings and the export

    @Test
    void forumSettings_defaultOn_setOff() {
        assertThat(settings.getMyForumSettings(bob).autoWatch()).isTrue();

        assertThat(settings.setMyForumSettings(bob, false).autoWatch()).isFalse();

        assertThat(settings.getMyForumSettings(bob).autoWatch()).isFalse();
        assertThat(settings.getMyForumSettings(ada).autoWatch()).isTrue();
        assertCode(() -> settings.setMyForumSettings(bob, null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void export_listsTheMembersRowsAndEffectiveSettings() {
        store.save(bob, TargetType.THREAD, thread.id(), WatchLevel.MUTED, NOW);
        store.save(ada, TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        var export = new SubscriptionExport(store);

        assertThat(export.subscriptionsOf(bob))
                .singleElement()
                .satisfies(row -> assertThat(row.level()).isEqualTo(WatchLevel.MUTED));
        assertThat(export.settingsOf(bob).autoWatch()).isTrue();
    }
}
