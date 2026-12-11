package com.edgefromzero.forum.moderation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.history.FakeRevisionStore;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FRM-12's {@code DELETE} decision through FRM-08's operations: a Thread or a Reply, audited, and the refusals. */
class ForumModerationDeleteTest {

    private static final Instant CREATED = Instant.parse("2026-12-12T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private FakeThreadStore threads;
    private FakeReplyStore replies;
    private FakeRevisionStore revisions;
    private AuditRecorder recorder;
    private ForumModeration moderation;
    private ModerationActor moderator;
    private Thread thread;

    @BeforeEach
    void setUp() {
        threads = new FakeThreadStore();
        replies = new FakeReplyStore();
        var members = new FakeMemberDirectory();
        recorder = mock(AuditRecorder.class);
        revisions = new FakeRevisionStore();
        moderation = new ForumModeration(
                threads,
                replies,
                new ModerationAudit(recorder, members),
                new EditHistory(revisions),
                Clock.fixed(NOW, ZoneOffset.UTC));
        var moderatorId = UUID.randomUUID();
        members.add(moderatorId, "mod");
        moderator = new ModerationActor(moderatorId, "203.0.113.9");
        thread = Thread.start(
                UUID.randomUUID(),
                3,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                CREATED);
        threads.put(thread);
    }

    private Reply reply(int number) {
        var reply = Reply.post(
                UUID.randomUUID(),
                thread.id(),
                number,
                UUID.randomUUID(),
                null,
                ReplyBody.of("<p>r" + number + "</p>", "r" + number),
                CREATED.plusSeconds(number));
        replies.put(reply);
        return reply;
    }

    private AuditEntry audited() {
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder).record(eq("forum"), entry.capture());
        return entry.getValue();
    }

    @Test
    void delete_thread_isGoneAndAudited() {
        moderation.delete(ModerationTarget.thread(thread.id()), moderator);

        assertThat(threads.row(3)).isEmpty();
        var entry = audited();
        assertThat(entry.action()).isEqualTo("thread.deleted");
        assertThat(entry.targetType()).isEqualTo("thread");
        assertThat(entry.actorLabel()).isEqualTo("mod");
        assertThat(entry.before()).containsEntry("status", "VISIBLE");
        assertThat(entry.after()).containsEntry("deleted", true);
    }

    @Test
    void delete_reply_clearsBodyRecountsAndForgetsTheAcceptedAnswerAndRevisions() {
        var first = reply(1);
        var second = reply(2);
        revisions.appendReply(thread.id(), first.id(), "<p>old</p>", first.authorId(), CREATED);
        revisions.appendReply(thread.id(), second.id(), "<p>kept</p>", second.authorId(), CREATED);
        var stored = threads.row(3).orElseThrow();
        stored.acceptAnswer(first.id());
        stored.repliesChanged(2, CREATED);
        threads.updateReplies(stored);

        moderation.delete(ModerationTarget.reply(first.id()), moderator);

        var gone = replies.findById(first.id()).orElseThrow();
        assertThat(gone.deleted()).isTrue();
        assertThat(gone.body()).isNull();
        var after = threads.row(3).orElseThrow();
        assertThat(after.activity().replyCount()).isEqualTo(1);
        assertThat(after.acceptedReplyId()).isNull();
        assertThat(revisions.countOfReply(first.id())).isZero();
        assertThat(revisions.countOfReply(second.id())).isEqualTo(1);
        var entry = audited();
        assertThat(entry.action()).isEqualTo("reply.deleted");
        assertThat(entry.targetType()).isEqualTo("reply");
    }

    @Test
    void delete_unknownOrDeleted_isNotFound() {
        assertThatThrownBy(() -> moderation.delete(ModerationTarget.thread(UUID.randomUUID()), moderator))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ThreadErrorCode.THREAD_NOT_FOUND));
        var first = reply(1);
        moderation.delete(ModerationTarget.reply(first.id()), moderator);
        assertThatThrownBy(() -> moderation.delete(ModerationTarget.reply(first.id()), moderator))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ReplyErrorCode.REPLY_NOT_FOUND));
    }

    @Test
    void deleteByModerator_anyStatus_onlyOnce() {
        var hidden = reply(1);
        hidden.hide(NOW);
        assertThat(hidden.deleteByModerator(NOW)).isTrue();
        assertThat(hidden.deletedAt()).isEqualTo(NOW);
        assertThat(hidden.deleteByModerator(NOW)).isFalse();
    }
}
