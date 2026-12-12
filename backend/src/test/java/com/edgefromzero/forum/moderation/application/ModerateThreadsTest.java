package com.edgefromzero.forum.moderation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.history.FakeRevisionStore;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.AcceptedAnswerViews;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FRM-08's application rules over in-memory stores: each action, its audit entry, and the refusals. */
class ModerateThreadsTest {

    private static final Instant CREATED = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final long NUMBER = 7;

    private FakeThreadStore threads;
    private FakeReplyStore replies;
    private FakeCategoryStore categories;
    private FakeMemberDirectory members;
    private AuditRecorder recorder;
    private ForumModeration moderation;
    private ModerateThreads moderate;
    private ModerationActor moderator;
    private Category general;
    private Category other;
    private Category blog;
    private Thread thread;

    @BeforeEach
    void setUp() {
        threads = new FakeThreadStore();
        replies = new FakeReplyStore();
        categories = new FakeCategoryStore();
        members = new FakeMemberDirectory();
        recorder = mock(AuditRecorder.class);
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var audit = new ModerationAudit(recorder, members);
        var reactions = new PostReactions(new FakeReactionStore());
        moderation = new ForumModeration(threads, replies, audit, new EditHistory(new FakeRevisionStore()), clock);
        moderate = new ModerateThreads(
                threads,
                replies,
                categories,
                moderation,
                audit,
                members,
                new AcceptedAnswerViews(
                        new FakeAcceptedAnswerStore(), members, reactions, new ThreadTags(new FakeTagStore())),
                reactions,
                clock);
        var moderatorId = UUID.randomUUID();
        members.add(moderatorId, "mod");
        moderator = new ModerationActor(moderatorId, "203.0.113.9");
        general = category("general", null);
        other = category("other", null);
        blog = category("blog-discussions", SystemKey.BLOG_DISCUSSIONS);
        var author = UUID.randomUUID();
        members.add(author, "ada");
        thread = Thread.start(
                UUID.randomUUID(),
                NUMBER,
                general.id(),
                author,
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                CREATED);
        threads.put(thread);
    }

    private Category category(String slug, SystemKey key) {
        var category = new Category(
                UUID.randomUUID(),
                slug,
                CategoryDetails.of("Name " + slug, null, 0, "#aabbcc", "EVERYONE", false),
                key,
                CREATED,
                CREATED,
                0);
        categories.put(category);
        return category;
    }

    private Thread stored() {
        return threads.row(NUMBER).orElseThrow();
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

    private void storeThread(Thread.Activity activity, UUID acceptedReplyId) {
        var t = stored();
        threads.put(new Thread(
                t.id(),
                t.number(),
                t.slug(),
                t.categoryId(),
                t.authorId(),
                t.content(),
                activity,
                acceptedReplyId,
                t.createdAt(),
                t.updatedAt(),
                t.editedAt(),
                t.version()));
    }

    private AuditEntry onlyAudit() {
        var captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder).record(eq("forum"), captor.capture());
        return captor.getValue();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    // --- pin

    @Test
    void setThreadPin_global_isStoredAndAudited() {
        var view = moderate.setThreadPin(moderator, NUMBER, Pinned.GLOBAL);

        assertThat(view.pinned()).isEqualTo(Pinned.GLOBAL);
        assertThat(stored().activity().pinned()).isEqualTo(Pinned.GLOBAL);
        assertThat(stored().version()).isZero();
        var entry = onlyAudit();
        assertThat(entry.action()).isEqualTo("thread.pinned");
        assertThat(entry.actorId()).isEqualTo(moderator.id());
        assertThat(entry.actorLabel()).isEqualTo("mod");
        assertThat(entry.targetType()).isEqualTo("thread");
        assertThat(entry.targetId()).isEqualTo(thread.id().toString());
        assertThat(entry.ip()).isEqualTo("203.0.113.9");
        assertThat(entry.before()).isEqualTo(Map.of("pinned", "NONE"));
        assertThat(entry.after()).isEqualTo(Map.of("pinned", "GLOBAL"));
    }

    @Test
    void setThreadPin_none_isUnpinned() {
        moderate.setThreadPin(moderator, NUMBER, Pinned.CATEGORY);

        moderate.setThreadPin(moderator, NUMBER, Pinned.NONE);

        var captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder, times(2)).record(eq("forum"), captor.capture());
        assertThat(captor.getAllValues().get(1).action()).isEqualTo("thread.unpinned");
        assertThat(captor.getAllValues().get(1).before()).isEqualTo(Map.of("pinned", "CATEGORY"));
        assertThat(stored().activity().pinned()).isEqualTo(Pinned.NONE);
    }

    @Test
    void setThreadPin_unchanged_writesAndAuditsNothing() {
        var writes = threads.writes;

        moderate.setThreadPin(moderator, NUMBER, Pinned.NONE);

        assertThat(threads.writes).isEqualTo(writes);
        verify(recorder, never()).record(any(), any());
    }

    @Test
    void setThreadPin_unknownThread_isThreadNotFound() {
        assertCode(() -> moderate.setThreadPin(moderator, 99, Pinned.GLOBAL), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    // --- lock

    @Test
    void setThreadLock_lockAndUnlock_areAuditedOnce() {
        assertThat(moderate.setThreadLock(moderator, NUMBER, true).locked()).isTrue();
        moderate.setThreadLock(moderator, NUMBER, true);
        assertThat(moderate.setThreadLock(moderator, NUMBER, false).locked()).isFalse();

        var captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder, times(2)).record(eq("forum"), captor.capture());
        assertThat(captor.getAllValues())
                .extracting(AuditEntry::action)
                .containsExactly("thread.locked", "thread.unlocked");
        assertThat(captor.getAllValues().get(0).before()).isEqualTo(Map.of("locked", false));
        assertThat(captor.getAllValues().get(0).after()).isEqualTo(Map.of("locked", true));
    }

    @Test
    void lock_systemActor_isAuditedAsSystem() {
        moderation.lock(thread.id(), true, ModerationActor.system());

        assertThat(stored().activity().locked()).isTrue();
        var entry = onlyAudit();
        assertThat(entry.actorId()).isNull();
        assertThat(entry.actorLabel()).isEqualTo("system");
        assertThat(entry.ip()).isNull();
        assertThat(entry.action()).isEqualTo("thread.locked");
    }

    @Test
    void lock_unknownThread_isThreadNotFound() {
        assertCode(
                () -> moderation.lock(UUID.randomUUID(), true, ModerationActor.system()),
                ThreadErrorCode.THREAD_NOT_FOUND);
    }

    // --- move

    @Test
    void moveThread_otherCategory_isMovedAndAudited() {
        var view = moderate.moveThread(moderator, NUMBER, other.id());

        assertThat(view.category().id()).isEqualTo(other.id());
        assertThat(stored().categoryId()).isEqualTo(other.id());
        var entry = onlyAudit();
        assertThat(entry.action()).isEqualTo("thread.moved");
        assertThat(entry.before()).isEqualTo(Map.of("categoryId", general.id().toString()));
        assertThat(entry.after()).isEqualTo(Map.of("categoryId", other.id().toString()));
    }

    @Test
    void moveThread_refusals_haveTheirCodesAndWriteNothing() {
        assertCode(
                () -> moderate.moveThread(moderator, NUMBER, UUID.randomUUID()), CategoryErrorCode.CATEGORY_NOT_FOUND);
        assertCode(() -> moderate.moveThread(moderator, NUMBER, general.id()), ModerationErrorCode.SAME_CATEGORY);
        assertCode(
                () -> moderate.moveThread(moderator, NUMBER, blog.id()), ModerationErrorCode.SYSTEM_CATEGORY_PROTECTED);
        assertCode(() -> moderate.moveThread(moderator, 99, other.id()), ThreadErrorCode.THREAD_NOT_FOUND);

        assertThat(stored().categoryId()).isEqualTo(general.id());
        verify(recorder, never()).record(any(), any());
    }

    @Test
    void moveThread_discussionThreadOutOfTheSystemCategory_isProtected() {
        var t = stored();
        threads.put(new Thread(
                t.id(),
                t.number(),
                t.slug(),
                blog.id(),
                null,
                t.content(),
                new Thread.Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, 0, CREATED, 0, UUID.randomUUID()),
                null,
                t.createdAt(),
                t.updatedAt(),
                null,
                0));

        assertCode(
                () -> moderate.moveThread(moderator, NUMBER, other.id()),
                ModerationErrorCode.SYSTEM_CATEGORY_PROTECTED);
    }

    // --- hide and restore a Thread

    @Test
    void hideThread_visible_isHiddenWithTheReasonInTheAuditOnly() {
        var view = moderate.hideThread(moderator, NUMBER, "  Off-topic spam  ");

        assertThat(view.hidden()).isTrue();
        assertThat(stored().activity().status()).isEqualTo(ThreadStatus.HIDDEN);
        var entry = onlyAudit();
        assertThat(entry.action()).isEqualTo("thread.hidden");
        assertThat(entry.before()).isEqualTo(Map.of("status", "VISIBLE"));
        assertThat(entry.after()).isEqualTo(Map.of("status", "HIDDEN", "reason", "Off-topic spam"));
    }

    @Test
    void hideThread_withoutReason_auditsTheStatusOnly() {
        moderate.hideThread(moderator, NUMBER, null);

        assertThat(onlyAudit().after()).isEqualTo(Map.of("status", "HIDDEN"));
    }

    @Test
    void hideThread_alreadyHidden_isAlreadyHidden_restore_isVisibleAgain() {
        moderate.hideThread(moderator, NUMBER, null);
        assertCode(() -> moderate.hideThread(moderator, NUMBER, null), ModerationErrorCode.ALREADY_HIDDEN);

        var view = moderate.restoreThread(moderator, NUMBER);

        assertThat(view.hidden()).isFalse();
        assertThat(stored().activity().status()).isEqualTo(ThreadStatus.VISIBLE);
        assertCode(() -> moderate.restoreThread(moderator, NUMBER), ModerationErrorCode.NOT_HIDDEN);
        var captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder, times(2)).record(eq("forum"), captor.capture());
        assertThat(captor.getAllValues().get(1).action()).isEqualTo("thread.restored");
        assertThat(captor.getAllValues().get(1).after()).isEqualTo(Map.of("status", "VISIBLE"));
    }

    @Test
    void hideThread_pendingApproval_isAlreadyHidden() {
        storeThread(new Thread.Activity(ThreadStatus.PENDING_APPROVAL, Pinned.NONE, false, 0, CREATED, 0, null), null);

        assertCode(() -> moderate.hideThread(moderator, NUMBER, null), ModerationErrorCode.ALREADY_HIDDEN);
        assertCode(() -> moderate.restoreThread(moderator, NUMBER), ModerationErrorCode.NOT_HIDDEN);
    }

    @Test
    void hideThread_reasonTooShortOrLong_isValidationFailed() {
        assertCode(() -> moderate.hideThread(moderator, NUMBER, " ab "), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> moderate.hideThread(moderator, NUMBER, "x".repeat(301)), CommonErrorCode.VALIDATION_FAILED);
        assertThat(stored().activity().status()).isEqualTo(ThreadStatus.VISIBLE);
    }

    @Test
    void hide_byTarget_hidesThreadAndReply() {
        var reply = reply(1);

        moderation.hide(ModerationTarget.thread(thread.id()), "reports", ModerationActor.system());
        moderation.hide(ModerationTarget.reply(reply.id()), "reports", ModerationActor.system());

        assertThat(stored().activity().status()).isEqualTo(ThreadStatus.HIDDEN);
        assertThat(replies.findById(reply.id()).orElseThrow().status()).isEqualTo(ReplyStatus.HIDDEN);

        moderation.restore(ModerationTarget.reply(reply.id()), ModerationActor.system());
        moderation.restore(ModerationTarget.thread(thread.id()), ModerationActor.system());

        assertThat(stored().activity().status()).isEqualTo(ThreadStatus.VISIBLE);
        assertThat(replies.findById(reply.id()).orElseThrow().status()).isEqualTo(ReplyStatus.VISIBLE);
        var captor = ArgumentCaptor.forClass(AuditEntry.class);
        verify(recorder, times(4)).record(eq("forum"), captor.capture());
        assertThat(captor.getAllValues())
                .extracting(AuditEntry::action)
                .containsExactly("thread.hidden", "reply.hidden", "reply.restored", "thread.restored");
        assertThat(captor.getAllValues())
                .allSatisfy(entry -> assertThat(entry.actorLabel()).isEqualTo("system"));
    }

    // --- hide and restore a Reply

    @Test
    void hideReply_acceptedAnswer_isHiddenRecountedAndUnaccepted_restoreDoesNotReaccept() {
        var first = reply(1);
        reply(2);
        storeThread(new Thread.Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, 2, CREATED, 0, null), first.id());

        var view = moderate.hideReply(moderator, NUMBER, 1, "Personal attack");

        assertThat(view.hidden()).isTrue();
        assertThat(view.number()).isEqualTo(1);
        assertThat(stored().activity().replyCount()).isEqualTo(1);
        assertThat(stored().acceptedReplyId()).isNull();
        var entry = onlyAudit();
        assertThat(entry.action()).isEqualTo("reply.hidden");
        assertThat(entry.targetType()).isEqualTo("reply");
        assertThat(entry.targetId()).isEqualTo(first.id().toString());
        assertThat(entry.after()).isEqualTo(Map.of("status", "HIDDEN", "reason", "Personal attack"));

        var restored = moderate.restoreReply(moderator, NUMBER, 1);

        assertThat(restored.hidden()).isFalse();
        assertThat(stored().activity().replyCount()).isEqualTo(2);
        assertThat(stored().acceptedReplyId()).isNull();
        assertCode(() -> moderate.restoreReply(moderator, NUMBER, 1), ModerationErrorCode.NOT_HIDDEN);
    }

    @Test
    void hideReply_otherAccepted_keepsTheAnswer() {
        var first = reply(1);
        reply(2);
        storeThread(new Thread.Activity(ThreadStatus.VISIBLE, Pinned.NONE, false, 2, CREATED, 0, null), first.id());

        moderate.hideReply(moderator, NUMBER, 2, null);

        assertThat(stored().acceptedReplyId()).isEqualTo(first.id());
        assertThat(stored().activity().replyCount()).isEqualTo(1);
    }

    @Test
    void hideReply_hiddenUnknownOrDeleted_isRefused() {
        reply(1);
        moderate.hideReply(moderator, NUMBER, 1, null);
        assertCode(() -> moderate.hideReply(moderator, NUMBER, 1, null), ModerationErrorCode.ALREADY_HIDDEN);
        assertCode(() -> moderate.hideReply(moderator, NUMBER, 9, null), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> moderate.hideReply(moderator, 99, 1, null), ThreadErrorCode.THREAD_NOT_FOUND);
        var deleted = reply(2);
        deleted.deleteBy(deleted.authorId(), NOW);
        replies.put(deleted);
        assertCode(() -> moderate.hideReply(moderator, NUMBER, 2, null), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(
                () -> moderation.hideReply(UUID.randomUUID(), null, ModerationActor.system()),
                ReplyErrorCode.REPLY_NOT_FOUND);
    }
}
