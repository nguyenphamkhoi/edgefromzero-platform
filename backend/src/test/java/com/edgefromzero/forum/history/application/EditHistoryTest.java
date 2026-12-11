package com.edgefromzero.forum.history.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.forum.antispam.FakeForumImageStore;
import com.edgefromzero.forum.antispam.FakePostingStore;
import com.edgefromzero.forum.antispam.application.PostingGuard;
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.history.FakeRevisionStore;
import com.edgefromzero.forum.mention.FakeMentionStore;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ManageReplies;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.AcceptedAnswerViews;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ForumWriters;
import com.edgefromzero.forum.thread.application.ManageThreads;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EditHistoryTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String TITLE = "How much do you risk per trade?";
    private static final String BODY = "<p>Original body</p>";

    private FakeThreadStore threads;
    private FakeReplyStore replies;
    private FakeRevisionStore revisions;
    private FakeMemberDirectory members;
    private MovableClock clock;
    private ManageThreads manageThreads;
    private ManageReplies manageReplies;
    private ReadEditHistory read;
    private Category category;
    private ForumActor ada;
    private ForumActor bob;
    private ForumActor moderator;

    /** A clock the test moves forward, as {@code Clock.fixed} cannot. */
    private static final class MovableClock extends Clock {
        private Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        threads = new FakeThreadStore();
        replies = new FakeReplyStore();
        revisions = new FakeRevisionStore();
        members = new FakeMemberDirectory();
        clock = new MovableClock();
        var categories = new FakeCategoryStore();
        var history = new EditHistory(revisions);
        var writers = new ForumWriters(members);
        var audit = mock(AuditRecorder.class);
        var reactions = new PostReactions(new FakeReactionStore());
        var reads = new ReadTracking(new FakeReadStateStore(), new FakeMemberActivityStore(), clock);
        var threadTags = new ThreadTags(new FakeTagStore());
        var outbox = mock(OutboxPublisher.class);
        var subscriptions = new FakeSubscriptionStore();
        var recipients = new RecipientPicker(subscriptions);
        var mentions = new Mentions(new FakeMentionStore(), members, recipients, outbox, clock);
        manageThreads = new ManageThreads(
                threads,
                categories,
                writers,
                threadTags,
                new HtmlSanitizer(),
                new AcceptedAnswerViews(new FakeAcceptedAnswerStore(), members, reactions, threadTags),
                audit,
                new Subscriptions(subscriptions, clock),
                mentions,
                reads,
                history,
                new PostingGuard(
                        new FakeSiteSettings(),
                        new FakePostingStore(),
                        new FakeForumImageStore(),
                        (token, ip) -> true,
                        clock),
                clock);
        manageReplies = new ManageReplies(
                replies,
                threads,
                writers,
                new HtmlSanitizer(),
                members,
                outbox,
                audit,
                new Subscriptions(subscriptions, clock),
                recipients,
                reactions,
                mentions,
                reads,
                history,
                new PostingGuard(
                        new FakeSiteSettings(),
                        new FakePostingStore(),
                        new FakeForumImageStore(),
                        (token, ip) -> true,
                        clock),
                clock);
        read = new ReadEditHistory(revisions, threads, replies, members);
        category = Category.create(
                UUID.randomUUID(),
                "strategy",
                CategoryDetails.of("Strategy", null, 0, "#aabbcc", "EVERYONE", false),
                NOW);
        categories.put(category);
        ada = member("ada", false);
        bob = member("bob", false);
        moderator = member("mod", true);
    }

    private ForumActor member(String handle, boolean moderates) {
        var id = UUID.randomUUID();
        members.add(id, handle);
        return new ForumActor(id, moderates, "203.0.113.9");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private long start() {
        return manageThreads.startThread(ada, category.id(), TITLE, BODY, null).number();
    }

    private void at(Duration afterCreation) {
        clock.now = NOW.plus(afterCreation);
    }

    // --- thread edits

    @Test
    void editThread_withinFiveMinutes_keepsNoRevisionAndNoMarker() {
        var number = start();
        at(Duration.ofMinutes(5));

        var view = manageThreads.editThread(ada, number, 0, "A better title for this", "<p>Fixed a typo</p>", null);

        assertThat(view.editedAt()).isNull();
        assertThat(view.bodyHtml()).isEqualTo("<p>Fixed a typo</p>");
        assertThat(revisions.rows).isEmpty();
        assertThat(read.listThreadRevisions(ada, number, 0, 20).total()).isZero();
    }

    @Test
    void editThread_laterTwice_keepsTheReplacedVersionsNewestFirst() {
        var number = start();
        at(Duration.ofMinutes(5).plusSeconds(1));
        var first = clock.now;
        manageThreads.editThread(ada, number, 0, "A second title for this", "<p>Second</p>", null);
        at(Duration.ofHours(2));

        var view = manageThreads.editThread(ada, number, 1, "A third title for this", "<p>Third</p>", null);

        assertThat(view.editedAt()).isEqualTo(clock.now);
        var page = read.listThreadRevisions(ada, number, 0, 20);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(ForumRevisionView::revision).containsExactly(2, 1);
        var newest = page.items().get(0);
        assertThat(newest.title()).isEqualTo("A second title for this");
        assertThat(newest.bodyHtml()).isEqualTo("<p>Second</p>");
        assertThat(newest.editedAt()).isEqualTo(clock.now);
        var oldest = page.items().get(1);
        assertThat(oldest.title()).isEqualTo(TITLE);
        assertThat(oldest.bodyHtml()).isEqualTo(BODY);
        assertThat(oldest.editedAt()).isEqualTo(first);
        assertThat(oldest.editedBy().handle()).isEqualTo("ada");
    }

    @Test
    void editThread_changingNothingLater_keepsNoRevision() {
        var number = start();
        at(Duration.ofHours(1));

        var view = manageThreads.editThread(ada, number, 0, TITLE, BODY, null);

        assertThat(view.editedAt()).isNull();
        assertThat(revisions.rows).isEmpty();
    }

    @Test
    void editThread_byAModerator_showsInTheAuthorsHistoryWithTheModerator() {
        var number = start();
        at(Duration.ofDays(3));

        manageThreads.editThread(moderator, number, 0, "Edited by a moderator", "<p>Cleaned</p>", null);

        var page = read.listThreadRevisions(ada, number, 0, 20);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).editedBy().id()).isEqualTo(moderator.id());
        assertThat(page.items().get(0).editedBy().handle()).isEqualTo("mod");
        assertThat(read.listThreadRevisions(moderator, number, 0, 20).total()).isEqualTo(1);
    }

    // --- thread history access and paging

    @Test
    void listThreadRevisions_anotherMemberOrUnknown_isThreadNotFound() {
        var number = start();

        assertCode(() -> read.listThreadRevisions(bob, number, 0, 20), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> read.listThreadRevisions(ada, 999, 0, 20), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void listThreadRevisions_systemThread_isForModeratorsOnly() {
        var system = Thread.start(
                UUID.randomUUID(), 77, category.id(), null, ThreadContent.of(TITLE, BODY, "Original body"), NOW);
        threads.put(system);

        assertCode(() -> read.listThreadRevisions(ada, 77, 0, 20), ThreadErrorCode.THREAD_NOT_FOUND);
        assertThat(read.listThreadRevisions(moderator, 77, 0, 20).items()).isEmpty();
    }

    @Test
    void listThreadRevisions_badPaging_isValidationFailed() {
        var number = start();

        assertCode(() -> read.listThreadRevisions(ada, number, -1, 20), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreadRevisions(ada, number, 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read.listThreadRevisions(ada, number, 0, 51), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void listThreadRevisions_pages_withOneDirectoryCallPerPage() {
        var number = start();
        for (var version = 0; version < 3; version++) {
            at(Duration.ofMinutes(10 + version));
            manageThreads.editThread(
                    version % 2 == 0 ? ada : moderator, number, version, "Edited title number " + version, BODY, null);
        }
        members.calls = 0;

        var page = read.listThreadRevisions(ada, number, 1, 2);

        assertThat(page.total()).isEqualTo(3);
        assertThat(page.items()).extracting(ForumRevisionView::revision).containsExactly(1);
        assertThat(members.calls).isEqualTo(1);
    }

    // --- reply edits and history

    private int reply(long number) {
        return manageReplies.postReply(bob, number, "<p>I risk 1 %</p>", null).number();
    }

    @Test
    void editReply_laterByTheAuthorAndAModerator_keepsTwoRevisions() {
        var number = start();
        var replyNumber = reply(number);
        at(Duration.ofMinutes(6));
        manageReplies.editReply(bob, number, replyNumber, 0, "<p>I risk 2 %</p>");
        at(Duration.ofDays(2));

        var view = manageReplies.editReply(moderator, number, replyNumber, 1, "<p>Moderated</p>");

        assertThat(view.editedAt()).isEqualTo(clock.now);
        var page = read.listReplyRevisions(bob, number, replyNumber, 0, 20);
        assertThat(page.items()).extracting(ForumRevisionView::revision).containsExactly(2, 1);
        assertThat(page.items())
                .extracting(ForumRevisionView::bodyHtml)
                .containsExactly("<p>I risk 2 %</p>", "<p>I risk 1 %</p>");
        assertThat(page.items().get(0).title()).isNull();
        assertThat(page.items().get(0).editedBy().handle()).isEqualTo("mod");
        assertThat(page.items().get(1).editedBy().handle()).isEqualTo("bob");
        assertThat(read.listThreadRevisions(ada, number, 0, 20).total()).isZero();
    }

    @Test
    void editReply_withinFiveMinutes_keepsNoRevisionAndNoMarker() {
        var number = start();
        var replyNumber = reply(number);
        at(Duration.ofMinutes(5));

        var view = manageReplies.editReply(bob, number, replyNumber, 0, "<p>I risk 2 %</p>");

        assertThat(view.editedAt()).isNull();
        assertThat(revisions.rows).isEmpty();
    }

    @Test
    void listReplyRevisions_anotherMemberUnknownOrDeleted_isReplyNotFound() {
        var number = start();
        var replyNumber = reply(number);
        at(Duration.ofMinutes(6));
        manageReplies.editReply(bob, number, replyNumber, 0, "<p>I risk 2 %</p>");

        assertCode(() -> read.listReplyRevisions(ada, number, replyNumber, 0, 20), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> read.listReplyRevisions(bob, number, 9, 0, 20), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> read.listReplyRevisions(bob, 999, replyNumber, 0, 20), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> read.listReplyRevisions(bob, number, replyNumber, 0, 51), CommonErrorCode.VALIDATION_FAILED);

        manageReplies.deleteOwnReply(bob, number, replyNumber);

        assertThat(revisions.rows).isEmpty();
        assertCode(() -> read.listReplyRevisions(bob, number, replyNumber, 0, 20), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(
                () -> read.listReplyRevisions(moderator, number, replyNumber, 0, 20), ReplyErrorCode.REPLY_NOT_FOUND);
    }

    @Test
    void listReplyRevisions_hiddenReply_keepsItsHistory() {
        var number = start();
        var replyNumber = reply(number);
        at(Duration.ofMinutes(6));
        manageReplies.editReply(bob, number, replyNumber, 0, "<p>I risk 2 %</p>");
        var threadId = threads.row(number).orElseThrow().id();
        replies.setStatus(replies.row(threadId, replyNumber).orElseThrow(), ReplyStatus.HIDDEN);

        assertThat(read.listReplyRevisions(bob, number, replyNumber, 0, 20).total())
                .isEqualTo(1);
        assertThat(read.listReplyRevisions(moderator, number, replyNumber, 0, 20)
                        .total())
                .isEqualTo(1);
    }
}
