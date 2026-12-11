package com.edgefromzero.forum.thread.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.readtracking.application.ReadState;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.application.TagErrorCode;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.tag.domain.Tag;
import com.edgefromzero.forum.tag.domain.TagName;
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadThreadsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    private FakeThreadStore store;
    private FakeCategoryStore categories;
    private FakeTagStore tags;
    private FakeMemberDirectory members;
    private FakeAcceptedAnswerStore answers;
    private FakeReactionStore reactions;
    private FakeReadStateStore readStates;
    private ReadThreads read;
    private Category strategy;
    private Category questions;
    private UUID ada;

    @BeforeEach
    void setUp() {
        store = new FakeThreadStore();
        categories = new FakeCategoryStore();
        tags = new FakeTagStore();
        store.tags = tags;
        members = new FakeMemberDirectory();
        answers = new FakeAcceptedAnswerStore();
        reactions = new FakeReactionStore();
        readStates = new FakeReadStateStore();
        var threadTags = new ThreadTags(tags);
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        read = new ReadThreads(
                store,
                categories,
                members,
                new AcceptedAnswerViews(answers, members, new PostReactions(reactions), threadTags),
                clock,
                threadTags,
                new ReadTracking(readStates, new FakeMemberActivityStore(), clock));
        strategy = Category.create(
                UUID.randomUUID(),
                "strategy",
                CategoryDetails.of("Strategy", null, 0, "#aabbcc", "EVERYONE", false),
                NOW);
        questions = Category.create(
                UUID.randomUUID(),
                "questions",
                CategoryDetails.of("Questions", null, 1, "#aabbcc", "EVERYONE", true),
                NOW);
        categories.put(strategy);
        categories.put(questions);
        store.qaCategories.add(questions.id());
        ada = UUID.randomUUID();
        members.add(ada, "ada");
    }

    private Thread thread(long number, Category category, UUID author, int replies, Instant activity) {
        var started = Thread.start(
                UUID.randomUUID(),
                number,
                category.id(),
                author,
                ThreadContent.of("Thread number " + number, "<p>b</p>", "b"),
                NOW);
        var state = new Thread.Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, replies, activity, 0, null);
        var stored = FakeThreadStore.with(started, state);
        store.put(stored);
        return stored;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void listThreads_latest_newestActivityFirstWithAuthorsInOneDirectoryCall() {
        thread(1, strategy, ada, 0, NOW);
        thread(2, strategy, ada, 3, NOW.plusSeconds(60));
        thread(3, questions, null, 0, NOW.plusSeconds(30));

        var page = read.listThreads(null, null, null, null, 0, 20, null);

        assertThat(page.items()).extracting(ThreadListItem::number).containsExactly(2L, 3L, 1L);
        assertThat(page.total()).isEqualTo(3);
        assertThat(page.items().get(0).author().handle()).isEqualTo("ada");
        assertThat(page.items().get(1).author()).isNull();
        assertThat(page.items().get(1).category().slug()).isEqualTo("questions");
        assertThat(members.calls).isEqualTo(1);
    }

    @Test
    void listThreads_byCategoryAndPage_filtersAndPages() {
        thread(1, strategy, ada, 0, NOW);
        thread(2, strategy, ada, 0, NOW.plusSeconds(1));
        thread(3, questions, ada, 0, NOW.plusSeconds(2));

        var page = read.listThreads("strategy", null, "latest", null, 1, 1, null);

        assertThat(page.items()).extracting(ThreadListItem::number).containsExactly(1L);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(1);
    }

    @Test
    void listThreads_unanswered_noReplyOrQaWithoutAcceptedAnswer() {
        thread(1, strategy, ada, 0, NOW);
        thread(2, strategy, ada, 2, NOW);
        thread(3, questions, ada, 2, NOW);

        var page = read.listThreads(null, null, "unanswered", null, 0, 20, null);

        assertThat(page.items()).extracting(ThreadListItem::number).containsExactlyInAnyOrder(1L, 3L);
    }

    @Test
    void listThreads_hiddenThread_isNotListed() {
        var hidden = thread(1, strategy, ada, 0, NOW);
        var a = hidden.activity();
        store.put(FakeThreadStore.with(
                hidden, new Thread.Activity(ThreadStatus.HIDDEN, a.pinned(), a.locked(), 0, a.lastReplyAt(), 0, null)));

        assertThat(read.listThreads(null, null, null, null, 0, 20, null).items())
                .isEmpty();
        assertCode(() -> read.getThread(1, null), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void listThreads_unknownSortPeriodOrBadPaging_isValidationFailed() {
        assertCode(() -> read.listThreads(null, null, "oldest", null, 0, 20, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, "top", "decade", 0, 20, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, "latest", "day", 0, 20, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, null, null, -1, 20, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, null, null, 0, 51, null), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, null, null, 0, 0, null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void listThreads_top_periodStartsAtTheClockMinusThePeriod_weekByDefault() {
        thread(1, strategy, ada, 0, NOW);

        read.listThreads(null, null, "top", null, 0, 20, null);
        assertThat(store.lastFilter.top()).isEqualTo(new ThreadStore.TopReactions(NOW.minus(Duration.ofDays(7))));
        read.listThreads(null, null, "top", "month", 0, 20, null);
        assertThat(store.lastFilter.top().since()).isEqualTo(NOW.minus(Duration.ofDays(30)));
        read.listThreads(null, null, "top", "year", 0, 20, null);
        assertThat(store.lastFilter.top().since()).isEqualTo(NOW.minus(Duration.ofDays(365)));
        var all = read.listThreads("strategy", null, "top", "all", 0, 20, null);
        assertThat(store.lastFilter.top().since()).isNull();
        assertThat(store.lastFilter.categoryId()).isEqualTo(strategy.id());
        assertThat(all.items()).extracting(ThreadListItem::number).containsExactly(1L);
        read.listThreads(null, null, "latest", "month", 0, 20, null);
        assertThat(store.lastFilter.top()).isNull();
    }

    @Test
    void listThreads_unknownCategory_isCategoryNotFound() {
        assertCode(() -> read.listThreads("nope", null, null, null, 0, 20, null), CategoryErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void listThreads_emptyPage_makesNoDirectoryCall() {
        assertThat(read.listThreads(null, null, null, null, 0, 20, null).items())
                .isEmpty();
        assertThat(members.calls).isZero();
    }

    private Tag tag(String name) {
        var tag = Tag.create(UUID.randomUUID(), TagName.of(name), NOW);
        tags.put(tag);
        return tag;
    }

    @Test
    void listThreads_byTagWithCategoryAndSort_filtersAndLoadsThePageTags() {
        var risk = tag("Risk");
        var psychology = tag("Psychology");
        var one = thread(1, strategy, ada, 0, NOW);
        var two = thread(2, strategy, ada, 0, NOW.plusSeconds(1));
        var three = thread(3, questions, ada, 0, NOW.plusSeconds(2));
        tags.threadTags.put(one.id(), new LinkedHashSet<>(List.of(risk.id(), psychology.id())));
        tags.threadTags.put(two.id(), new LinkedHashSet<>(List.of(psychology.id())));
        tags.threadTags.put(three.id(), new LinkedHashSet<>(List.of(risk.id())));

        var all = read.listThreads(null, "risk", null, null, 0, 20, null);
        var inCategory = read.listThreads("strategy", "risk", "unanswered", null, 0, 20, null);

        assertThat(all.items()).extracting(ThreadListItem::number).containsExactly(3L, 1L);
        assertThat(all.total()).isEqualTo(2);
        assertThat(all.items().get(1).tags())
                .containsExactly(new ThreadTag("psychology", "Psychology"), new ThreadTag("risk", "Risk"));
        assertThat(inCategory.items()).extracting(ThreadListItem::number).containsExactly(1L);
    }

    @Test
    void listThreads_unknownTag_isTagNotFound_knownTagWithoutThreads_isAnEmptyPage() {
        tag("Unused");

        assertCode(() -> read.listThreads(null, "nope", null, null, 0, 20, null), TagErrorCode.TAG_NOT_FOUND);
        var page = read.listThreads(null, "unused", null, null, 0, 20, null);
        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
    }

    @Test
    void getThread_withTags_showsThemByName() {
        var thread = thread(7, questions, ada, 0, NOW);
        var zulu = tag("Zulu");
        var alpha = tag("alpha");
        tags.threadTags.put(thread.id(), new LinkedHashSet<>(List.of(zulu.id(), alpha.id())));

        assertThat(read.getThread(7, null).tags())
                .containsExactly(new ThreadTag("alpha", "alpha"), new ThreadTag("zulu", "Zulu"));
    }

    @Test
    void getThread_visible_isTheWholeThread() {
        thread(7, questions, ada, 4, NOW);

        var view = read.getThread(7, null);

        assertThat(view.number()).isEqualTo(7);
        assertThat(view.slug()).isEqualTo("thread-number-7");
        assertThat(view.bodyHtml()).isEqualTo("<p>b</p>");
        assertThat(view.replyCount()).isEqualTo(4);
        assertThat(view.category().qaMode()).isTrue();
        assertThat(view.author().id()).isEqualTo(ada);
        assertThat(view.solved()).isFalse();
        assertThat(view.acceptedAnswer()).isNull();
        assertThat(view.reactions().counts().heart()).isZero();
        assertThat(view.reactions().mine()).isEmpty();
    }

    @Test
    void getThread_withAcceptedAnswer_showsItWithBothAuthorsInOneDirectoryCall() {
        var bob = UUID.randomUUID();
        members.add(bob, "bob");
        var stored = thread(7, questions, ada, 1, NOW);
        var answer = answers.add(stored.id(), 1, bob, NOW.plusSeconds(5));
        stored.acceptAnswer(answer.id());
        store.put(stored);

        var view = read.getThread(7, null);

        assertThat(view.solved()).isTrue();
        assertThat(view.acceptedAnswer().number()).isEqualTo(1);
        assertThat(view.acceptedAnswer().author().handle()).isEqualTo("bob");
        assertThat(view.acceptedAnswer().bodyHtml()).isEqualTo("<p>Answer 1</p>");
        assertThat(view.acceptedAnswer().createdAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(view.author().handle()).isEqualTo("ada");
        assertThat(members.calls).isEqualTo(1);
    }

    @Test
    void getThread_acceptedReplyNoLongerShown_leavesTheAnswerOut() {
        var stored = thread(7, questions, ada, 1, NOW);
        var answer = answers.add(stored.id(), 1, ada, NOW);
        stored.acceptAnswer(answer.id());
        store.put(stored);
        answers.hide(answer.id());

        assertThat(read.getThread(7, null).acceptedAnswer()).isNull();
    }

    @Test
    void getThread_withReactions_countsForEveryoneMineForTheViewerOnly() {
        var thread = thread(7, questions, ada, 0, NOW);
        var bob = UUID.randomUUID();
        var cy = UUID.randomUUID();
        reactions.put(new Reaction(ReactionTarget.THREAD, thread.id(), bob, ReactionKind.HEART), NOW);
        reactions.put(new Reaction(ReactionTarget.THREAD, thread.id(), bob, ReactionKind.THUMBS_UP), NOW);
        reactions.put(new Reaction(ReactionTarget.THREAD, thread.id(), cy, ReactionKind.HEART), NOW);

        var guest = read.getThread(7, null);
        var asBob = read.getThread(7, bob);

        assertThat(guest.reactions().counts().heart()).isEqualTo(2);
        assertThat(guest.reactions().counts().thumbs_up()).isEqualTo(1);
        assertThat(guest.reactions().mine()).isEmpty();
        assertThat(asBob.reactions().mine()).isEqualTo(List.of("thumbs_up", "heart"));
        assertThat(reactions.countQueries).isEqualTo(2);
        assertThat(reactions.kindQueries).isEqualTo(1);
    }

    @Test
    void listThreads_signedInViewer_getsReadStatesGuestNone() {
        var opened = thread(1, strategy, ada, 5, NOW);
        var never = thread(2, strategy, ada, 2, NOW.plusSeconds(1));
        var viewer = UUID.randomUUID();
        readStates.advance(viewer, opened.id(), 3, NOW);
        readStates.unread.put(opened.id(), 2);
        readStates.unread.put(never.id(), 2);

        var mine = read.listThreads(null, null, null, null, 0, 20, viewer);
        var guest = read.listThreads(null, null, null, null, 0, 20, null);

        assertThat(mine.items())
                .extracting(ThreadListItem::readState)
                .containsExactly(new ReadState(null, 2), new ReadState(3, 2));
        assertThat(guest.items()).extracting(ThreadListItem::readState).containsOnlyNulls();
    }

    @Test
    void getThread_signedInViewer_getsTheFirstUnreadGuestNone() {
        var stored = thread(7, questions, ada, 30, NOW);
        readStates.firstUnread.put(stored.id(), new FirstUnread(23, 1));

        assertThat(read.getThread(7, UUID.randomUUID()).firstUnread()).isEqualTo(new FirstUnread(23, 1));
        assertThat(read.getThread(7, null).firstUnread()).isNull();
    }

    @Test
    void getThread_unknown_isThreadNotFound() {
        assertCode(() -> read.getThread(404, null), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void pingThreadView_browserAddsOne_botAddsNothing() {
        thread(1, strategy, ada, 0, NOW);

        read.pingThreadView(1, BROWSER);
        read.pingThreadView(1, BROWSER);
        read.pingThreadView(1, "Googlebot/2.1");
        read.pingThreadView(1, null);

        assertThat(store.row(1).orElseThrow().activity().viewCount()).isEqualTo(2);
    }

    @Test
    void pingThreadView_unknownThread_isThreadNotFoundForBrowsersAndBots() {
        assertCode(() -> read.pingThreadView(9, BROWSER), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> read.pingThreadView(9, "Googlebot/2.1"), ThreadErrorCode.THREAD_NOT_FOUND);
    }
}
