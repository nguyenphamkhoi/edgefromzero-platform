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
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadThreadsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    private FakeThreadStore store;
    private FakeCategoryStore categories;
    private FakeMemberDirectory members;
    private FakeAcceptedAnswerStore answers;
    private ReadThreads read;
    private Category strategy;
    private Category questions;
    private UUID ada;

    @BeforeEach
    void setUp() {
        store = new FakeThreadStore();
        categories = new FakeCategoryStore();
        members = new FakeMemberDirectory();
        answers = new FakeAcceptedAnswerStore();
        read = new ReadThreads(store, categories, members, new AcceptedAnswerViews(answers, members));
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

        var page = read.listThreads(null, null, 0, 20);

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

        var page = read.listThreads("strategy", "latest", 1, 1);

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

        var page = read.listThreads(null, "unanswered", 0, 20);

        assertThat(page.items()).extracting(ThreadListItem::number).containsExactlyInAnyOrder(1L, 3L);
    }

    @Test
    void listThreads_hiddenThread_isNotListed() {
        var hidden = thread(1, strategy, ada, 0, NOW);
        var a = hidden.activity();
        store.put(FakeThreadStore.with(
                hidden, new Thread.Activity(ThreadStatus.HIDDEN, a.pinned(), a.locked(), 0, a.lastReplyAt(), 0, null)));

        assertThat(read.listThreads(null, null, 0, 20).items()).isEmpty();
        assertCode(() -> read.getThread(1), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void listThreads_topSortUnknownSortOrBadPaging_isValidationFailed() {
        assertCode(() -> read.listThreads(null, "top", 0, 20), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, "oldest", 0, 20), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, -1, 20), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, 0, 51), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreads(null, null, 0, 0), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void listThreads_unknownCategory_isCategoryNotFound() {
        assertCode(() -> read.listThreads("nope", null, 0, 20), CategoryErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void listThreads_emptyPage_makesNoDirectoryCall() {
        assertThat(read.listThreads(null, null, 0, 20).items()).isEmpty();
        assertThat(members.calls).isZero();
    }

    @Test
    void getThread_visible_isTheWholeThread() {
        thread(7, questions, ada, 4, NOW);

        var view = read.getThread(7);

        assertThat(view.number()).isEqualTo(7);
        assertThat(view.slug()).isEqualTo("thread-number-7");
        assertThat(view.bodyHtml()).isEqualTo("<p>b</p>");
        assertThat(view.replyCount()).isEqualTo(4);
        assertThat(view.category().qaMode()).isTrue();
        assertThat(view.author().id()).isEqualTo(ada);
        assertThat(view.solved()).isFalse();
        assertThat(view.acceptedAnswer()).isNull();
    }

    @Test
    void getThread_withAcceptedAnswer_showsItWithBothAuthorsInOneDirectoryCall() {
        var bob = UUID.randomUUID();
        members.add(bob, "bob");
        var stored = thread(7, questions, ada, 1, NOW);
        var answer = answers.add(stored.id(), 1, bob, NOW.plusSeconds(5));
        stored.acceptAnswer(answer.id());
        store.put(stored);

        var view = read.getThread(7);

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

        assertThat(read.getThread(7).acceptedAnswer()).isNull();
    }

    @Test
    void getThread_unknown_isThreadNotFound() {
        assertCode(() -> read.getThread(404), ThreadErrorCode.THREAD_NOT_FOUND);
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
