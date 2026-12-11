package com.edgefromzero.forum.thread.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AcceptAnswersTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeThreadStore threads;
    private FakeCategoryStore categories;
    private FakeAcceptedAnswerStore answers;
    private FakeMemberDirectory members;
    private OutboxPublisher outbox;
    private AuditRecorder audit;
    private AcceptAnswers accept;
    private Category questions;
    private Category talk;
    private ForumActor ada;
    private ForumActor bob;
    private ForumActor moderator;

    @BeforeEach
    void setUp() {
        threads = new FakeThreadStore();
        categories = new FakeCategoryStore();
        answers = new FakeAcceptedAnswerStore();
        members = new FakeMemberDirectory();
        outbox = mock(OutboxPublisher.class);
        audit = mock(AuditRecorder.class);
        accept = new AcceptAnswers(
                threads,
                categories,
                answers,
                new AcceptedAnswerViews(
                        answers,
                        members,
                        new PostReactions(new FakeReactionStore()),
                        new ThreadTags(new FakeTagStore())),
                new ForumWriters(members),
                outbox,
                audit,
                Clock.fixed(NOW, ZoneOffset.UTC));
        questions = Category.create(
                UUID.randomUUID(),
                "questions",
                CategoryDetails.of("Questions", null, 0, "#aabbcc", "EVERYONE", true),
                NOW);
        talk = Category.create(
                UUID.randomUUID(), "talk", CategoryDetails.of("Talk", null, 1, "#aabbcc", "EVERYONE", false), NOW);
        categories.put(questions);
        categories.put(talk);
        ada = member("ada", false);
        bob = member("bob", false);
        moderator = member("mod", true);
    }

    private ForumActor member(String handle, boolean moderates) {
        var id = UUID.randomUUID();
        members.add(id, handle);
        return new ForumActor(id, moderates, "203.0.113.9");
    }

    private Thread thread(long number, Category category, UUID author, boolean locked) {
        var started = Thread.start(
                UUID.randomUUID(),
                number,
                category.id(),
                author,
                ThreadContent.of("Question number " + number, "<p>q</p>", "q"),
                NOW);
        var state = new Thread.Activity(ThreadStatus.VISIBLE, Pinned.NONE, locked, 2, NOW, 0, null);
        var stored = FakeThreadStore.with(started, state);
        threads.put(stored);
        return stored;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private UUID accepted(long number) {
        return threads.row(number).orElseThrow().acceptedReplyId();
    }

    private AnswerEvents.AnswerAccepted published() {
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("forum"), eq(AnswerEvents.ACCEPTED), eq(AnswerEvents.VERSION), payload.capture());
        return (AnswerEvents.AnswerAccepted) payload.getValue();
    }

    @Test
    void acceptAnswer_threadAuthorOnBobsReply_marksItPublishesAndWritesNoAudit() {
        var thread = thread(1, questions, ada.id(), false);
        var reply = answers.add(thread.id(), 1, bob.id(), NOW);

        var view = accept.acceptAnswer(ada, 1, 1);

        assertThat(view.solved()).isTrue();
        assertThat(view.acceptedAnswer().number()).isEqualTo(1);
        assertThat(view.acceptedAnswer().author().handle()).isEqualTo("bob");
        assertThat(accepted(1)).isEqualTo(reply.id());
        assertThat(published())
                .isEqualTo(new AnswerEvents.AnswerAccepted(thread.id(), reply.id(), 1, bob.id(), ada.id()));
        verify(audit, never()).record(anyString(), any());
    }

    @Test
    void acceptAnswer_ownReply_marksItWithoutEvent() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, ada.id(), NOW);

        accept.acceptAnswer(ada, 1, 1);

        assertThat(accepted(1)).isNotNull();
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void acceptAnswer_sameReplyAgain_changesNothingAndPublishesOnce() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);
        accept.acceptAnswer(ada, 1, 1);
        var writes = threads.writes;

        accept.acceptAnswer(ada, 1, 1);

        assertThat(threads.writes).isEqualTo(writes);
        verify(outbox, times(1)).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void acceptAnswer_anotherReply_replacesTheFirstWithOneEventEach() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);
        var second = answers.add(thread.id(), 2, moderator.id(), NOW);
        accept.acceptAnswer(ada, 1, 1);

        accept.acceptAnswer(ada, 1, 2);

        assertThat(accepted(1)).isEqualTo(second.id());
        verify(outbox, times(2)).publish(eq("forum"), eq(AnswerEvents.ACCEPTED), eq(1), any());
    }

    @Test
    void acceptAnswer_moderatorOnAnotherMembersThread_writesTheAuditEntryBeforeAndAfter() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);
        answers.add(thread.id(), 2, bob.id(), NOW);
        accept.acceptAnswer(moderator, 1, 1);

        accept.acceptAnswer(moderator, 1, 2);

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, times(2)).record(eq("forum"), entry.capture());
        var first = entry.getAllValues().get(0);
        assertThat(first.action()).isEqualTo("thread.answer-changed");
        assertThat(first.targetType()).isEqualTo("thread");
        assertThat(first.targetId()).isEqualTo(thread.id().toString());
        assertThat(first.actorLabel()).isEqualTo("mod");
        assertThat(first.before()).isNull();
        assertThat(first.after()).isEqualTo(Map.of("replyNumber", 1));
        var second = entry.getAllValues().get(1);
        assertThat(second.before()).isEqualTo(Map.of("replyNumber", 1));
        assertThat(second.after()).isEqualTo(Map.of("replyNumber", 2));
    }

    @Test
    void acceptAnswer_systemThread_moderatorOnly() {
        var thread = thread(1, questions, null, false);
        answers.add(thread.id(), 1, bob.id(), NOW);

        assertCode(() -> accept.acceptAnswer(bob, 1, 1), CommonErrorCode.FORBIDDEN);
        accept.acceptAnswer(moderator, 1, 1);

        assertThat(accepted(1)).isNotNull();
        verify(audit).record(eq("forum"), any());
    }

    @Test
    void acceptAnswer_lockedThread_stillTakesAnAnswer() {
        var thread = thread(1, questions, ada.id(), true);
        answers.add(thread.id(), 1, bob.id(), NOW);

        assertThat(accept.acceptAnswer(ada, 1, 1).solved()).isTrue();
    }

    @Test
    void acceptAnswer_notTheAuthorNorAModerator_isForbidden() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);

        assertCode(() -> accept.acceptAnswer(bob, 1, 1), CommonErrorCode.FORBIDDEN);
        assertCode(() -> accept.clearAcceptedAnswer(bob, 1), CommonErrorCode.FORBIDDEN);
        assertThat(accepted(1)).isNull();
    }

    @Test
    void acceptAnswer_mutedAuthor_isMemberMuted() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);
        members.put(new MemberDirectory.Member(
                ada.id(), "ada", "Ada", null, 0, Set.of("MEMBER"), NOW.plus(Duration.ofDays(1))));

        assertCode(() -> accept.acceptAnswer(ada, 1, 1), ThreadErrorCode.MEMBER_MUTED);
        assertCode(() -> accept.clearAcceptedAnswer(ada, 1), ThreadErrorCode.MEMBER_MUTED);
    }

    @Test
    void acceptAnswer_notAQaCategory_isConflict() {
        var thread = thread(1, talk, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);

        assertCode(() -> accept.acceptAnswer(ada, 1, 1), AcceptedAnswerErrorCode.NOT_A_QA_CATEGORY);
        assertCode(() -> accept.clearAcceptedAnswer(moderator, 1), AcceptedAnswerErrorCode.NOT_A_QA_CATEGORY);
    }

    @Test
    void acceptAnswer_unknownThread_isThreadNotFound() {
        assertCode(() -> accept.acceptAnswer(ada, 9, 1), ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(() -> accept.clearAcceptedAnswer(ada, 9), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void acceptAnswer_firstPostUnknownHiddenOrOtherThreadsReply_isReplyNotFound() {
        var thread = thread(1, questions, ada.id(), false);
        var other = thread(2, questions, ada.id(), false);
        var hidden = answers.add(thread.id(), 1, bob.id(), NOW);
        answers.hide(hidden.id());
        answers.add(other.id(), 2, bob.id(), NOW);

        assertCode(() -> accept.acceptAnswer(ada, 1, 0), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> accept.acceptAnswer(ada, 1, 1), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> accept.acceptAnswer(ada, 1, 2), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> accept.acceptAnswer(ada, 1, 7), ReplyErrorCode.REPLY_NOT_FOUND);
    }

    @Test
    void clearAcceptedAnswer_set_clearsIt_none_changesNothing() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 1, bob.id(), NOW);
        accept.acceptAnswer(ada, 1, 1);

        accept.clearAcceptedAnswer(ada, 1);
        var writes = threads.writes;
        accept.clearAcceptedAnswer(ada, 1);

        assertThat(accepted(1)).isNull();
        assertThat(threads.writes).isEqualTo(writes);
        verify(audit, never()).record(anyString(), any());
        verify(outbox, times(1)).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void clearAcceptedAnswer_moderatorOnAnotherMembersThread_writesTheAuditEntry() {
        var thread = thread(1, questions, ada.id(), false);
        answers.add(thread.id(), 3, bob.id(), NOW);
        accept.acceptAnswer(ada, 1, 3);

        accept.clearAcceptedAnswer(moderator, 1);

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("forum"), entry.capture());
        assertThat(entry.getValue().before()).isEqualTo(Map.of("replyNumber", 3));
        assertThat(entry.getValue().after()).isNull();
    }
}
