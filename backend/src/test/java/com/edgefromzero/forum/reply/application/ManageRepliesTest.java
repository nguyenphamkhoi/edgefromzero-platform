package com.edgefromzero.forum.reply.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.forum.antispam.FakeForumImageStore;
import com.edgefromzero.forum.antispam.FakePostingStore;
import com.edgefromzero.forum.antispam.application.PostingGuard;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.history.FakeRevisionStore;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.mention.FakeMentionStore;
import com.edgefromzero.forum.mention.application.MentionEvents;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.mention.domain.MentionTarget;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ForumWriters;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageRepliesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String BODY = "<p>I risk <b>1 %</b>.</p>";

    private FakeReplyStore replies;
    private FakeThreadStore threads;
    private FakeMemberDirectory members;
    private OutboxPublisher outbox;
    private AuditRecorder audit;
    private MovableClock clock;
    private FakeSubscriptionStore subscriptions;
    private FakeMentionStore mentions;
    private FakeReadStateStore readStates;
    private ManageReplies manage;
    private Thread thread;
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
        replies = new FakeReplyStore();
        threads = new FakeThreadStore();
        members = new FakeMemberDirectory();
        outbox = mock(OutboxPublisher.class);
        audit = mock(AuditRecorder.class);
        clock = new MovableClock();
        subscriptions = new FakeSubscriptionStore();
        mentions = new FakeMentionStore();
        readStates = new FakeReadStateStore();
        var reads = new ReadTracking(readStates, new FakeMemberActivityStore(), clock);
        manage = new ManageReplies(
                replies,
                threads,
                new ForumWriters(members),
                new HtmlSanitizer(),
                members,
                outbox,
                audit,
                new Subscriptions(subscriptions, clock),
                new RecipientPicker(subscriptions),
                new PostReactions(new FakeReactionStore()),
                new Mentions(mentions, members, new RecipientPicker(subscriptions), outbox, clock),
                reads,
                new EditHistory(new FakeRevisionStore()),
                new PostingGuard(
                        new FakeSiteSettings(),
                        new FakePostingStore(),
                        new FakeForumImageStore(),
                        (token, ip) -> true,
                        clock),
                clock);
        ada = member("ada", false);
        bob = member("bob", false);
        moderator = member("mod", true);
        thread = Thread.start(
                UUID.randomUUID(),
                7,
                UUID.randomUUID(),
                ada.id(),
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                NOW.minusSeconds(3600));
        threads.put(thread);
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

    private ReplyView reply(ForumActor actor, Integer replyTo) {
        return manage.postReply(actor, 7, BODY, replyTo);
    }

    private Thread storedThread() {
        return threads.row(7).orElseThrow();
    }

    private void setThread(boolean locked, ThreadStatus status) {
        var a = storedThread().activity();
        threads.put(FakeThreadStore.with(
                storedThread(),
                new Thread.Activity(
                        status, Pinned.NONE, locked, a.replyCount(), a.lastReplyAt(), a.viewCount(), a.postId())));
    }

    // --- postReply

    @Test
    void postReply_valid_isNumberedCountedAndPublished() {
        var first = reply(bob, null);
        clock.now = NOW.plusSeconds(10);
        var second = reply(ada, 1);

        assertThat(first.number()).isEqualTo(1);
        assertThat(first.replyToNumber()).isNull();
        assertThat(first.author().handle()).isEqualTo("bob");
        assertThat(first.bodyHtml()).isEqualTo("<p>I risk 1 %.</p>");
        assertThat(second.number()).isEqualTo(2);
        assertThat(second.replyToNumber()).isEqualTo(1);
        assertThat(storedThread().activity().replyCount()).isEqualTo(2);
        assertThat(storedThread().activity().lastReplyAt()).isEqualTo(NOW.plusSeconds(10));
        assertThat(storedThread().version()).isZero();

        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox, org.mockito.Mockito.times(2))
                .publish(eq("forum"), eq(ReplyEvents.CREATED), eq(1), payload.capture());
        var event = (ReplyEvents.ReplyCreated) payload.getAllValues().get(0);
        var stored = replies.row(thread.id(), 1).orElseThrow();
        assertThat(event).isEqualTo(new ReplyEvents.ReplyCreated(thread.id(), stored.id(), 1, bob.id(), List.of()));
        assertThat(readStates.authorMoves)
                .containsExactly(bob.id() + "@" + thread.id() + "#1", ada.id() + "@" + thread.id() + "#2");
    }

    @Test
    void postReply_watchers_areTheRecipientsWithoutTheAuthorAndTheAuthorIsAutoWatching() {
        var carl = member("carl", false);
        var dana = member("dana", false);
        subscriptions.save(ada.id(), TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        subscriptions.save(carl.id(), TargetType.CATEGORY, thread.categoryId(), WatchLevel.WATCHING, NOW);
        subscriptions.save(dana.id(), TargetType.THREAD, thread.id(), WatchLevel.MUTED, NOW);
        subscriptions.save(dana.id(), TargetType.CATEGORY, thread.categoryId(), WatchLevel.WATCHING, NOW);

        reply(bob, null);

        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("forum"), eq(ReplyEvents.CREATED), eq(1), payload.capture());
        var event = (ReplyEvents.ReplyCreated) payload.getValue();
        assertThat(event.recipientIds())
                .containsExactlyElementsOf(
                        java.util.stream.Stream.of(ada.id(), carl.id()).sorted().toList());
        assertThat(subscriptions.levelOf(bob.id(), TargetType.THREAD, thread.id()))
                .contains(WatchLevel.WATCHING);
    }

    @Test
    void postReply_autoWatchOffOrAnExplicitRow_writesNoWatchingRow() {
        subscriptions.saveAutoWatch(bob.id(), false, NOW);
        subscriptions.save(ada.id(), TargetType.THREAD, thread.id(), WatchLevel.NORMAL, NOW);

        reply(bob, null);
        reply(ada, null);

        assertThat(subscriptions.levelOf(bob.id(), TargetType.THREAD, thread.id()))
                .isEmpty();
        assertThat(subscriptions.levelOf(ada.id(), TargetType.THREAD, thread.id()))
                .contains(WatchLevel.NORMAL);
    }

    @Test
    void postReply_blankBody_isValidationFailed() {
        assertCode(
                () -> manage.postReply(bob, 7, "<p> </p><script>x</script>", null), CommonErrorCode.VALIDATION_FAILED);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void postReply_mutedOrGone_isRefused() {
        members.put(new MemberDirectory.Member(
                bob.id(), "bob", "Bob", null, 0, Set.of("MEMBER"), NOW.plus(Duration.ofDays(1))));

        assertCode(() -> reply(bob, null), ThreadErrorCode.MEMBER_MUTED);
        assertCode(() -> reply(new ForumActor(UUID.randomUUID(), false, null), null), CommonErrorCode.FORBIDDEN);
    }

    @Test
    void postReply_unknownOrHiddenThread_isThreadNotFound() {
        assertCode(() -> manage.postReply(bob, 99, BODY, null), ThreadErrorCode.THREAD_NOT_FOUND);
        setThread(false, ThreadStatus.HIDDEN);
        assertCode(() -> reply(bob, null), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void postReply_lockedThread_refusesMembersButNotModerators() {
        setThread(true, ThreadStatus.VISIBLE);

        assertCode(() -> reply(bob, null), ReplyErrorCode.THREAD_LOCKED);
        assertThat(reply(moderator, null).number()).isEqualTo(1);
    }

    @Test
    void postReply_toAnUnknownDeletedOrHiddenReply_isReplyNotFound() {
        reply(bob, null);
        reply(bob, null);
        manage.deleteOwnReply(bob, 7, 1);
        replies.setStatus(replies.row(thread.id(), 2).orElseThrow(), ReplyStatus.HIDDEN);

        assertCode(() -> reply(ada, 9), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> reply(ada, 1), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> reply(ada, 2), ReplyErrorCode.REPLY_NOT_FOUND);
    }

    // --- editReply

    @Test
    void editReply_authorInWindow_setsBodyAndMarkerWithoutAudit() {
        reply(bob, null);
        clock.now = NOW.plus(Duration.ofHours(24));

        var edited = manage.editReply(bob, 7, 1, 0, "<p>Now 2 %</p>");

        assertThat(edited.bodyHtml()).isEqualTo("<p>Now 2 %</p>");
        assertThat(edited.editedAt()).isEqualTo(clock.now);
        assertThat(edited.version()).isEqualTo(1);
        assertThat(edited.author().handle()).isEqualTo("bob");
        verify(audit, never()).record(any(), any());
    }

    @Test
    void editReply_afterTheWindow_isClosedForTheAuthor_moderatorEditsWithAudit() {
        reply(bob, null);
        clock.now = NOW.plus(Duration.ofHours(24)).plusSeconds(1);

        assertCode(() -> manage.editReply(bob, 7, 1, 0, "<p>late</p>"), ThreadErrorCode.EDIT_WINDOW_CLOSED);
        var edited = manage.editReply(moderator, 7, 1, 0, "<p>moderated</p>");

        assertThat(edited.author().id()).isEqualTo(bob.id());
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("forum"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("reply.edited");
        assertThat(entry.getValue().targetType()).isEqualTo("reply");
        assertThat(entry.getValue().after()).isEqualTo(java.util.Map.of("threadNumber", 7L, "replyNumber", 1));
    }

    @Test
    void editReply_anotherMemberDeletedOrUnknown_isReplyNotFound() {
        reply(bob, null);
        reply(bob, null);
        manage.deleteOwnReply(bob, 7, 2);

        assertCode(() -> manage.editReply(ada, 7, 1, 0, BODY), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.editReply(bob, 7, 2, 0, BODY), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.editReply(bob, 7, 9, 0, BODY), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.editReply(bob, 99, 1, 0, BODY), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void editReply_staleOrLostVersion_isConflict() {
        reply(bob, null);
        manage.editReply(bob, 7, 1, 0, "<p>one</p>");

        assertCode(() -> manage.editReply(bob, 7, 1, 0, "<p>two</p>"), CommonErrorCode.CONFLICT);
        replies.loseNextUpdate = true;
        assertCode(() -> manage.editReply(bob, 7, 1, 1, "<p>two</p>"), CommonErrorCode.CONFLICT);
    }

    // --- deleteOwnReply

    @Test
    void deleteOwnReply_author_marksDeletedRecountsAndKeepsTheNumber() {
        reply(bob, null);
        reply(ada, 1);

        manage.deleteOwnReply(bob, 7, 1);

        var deleted = replies.row(thread.id(), 1).orElseThrow();
        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.body()).isNull();
        assertThat(storedThread().activity().replyCount()).isEqualTo(1);
        assertThat(replies.row(thread.id(), 2).orElseThrow().replyToNumber()).isEqualTo(1);
        assertThat(reply(ada, null).number()).isEqualTo(3);
    }

    @Test
    void deleteOwnReply_theAcceptedAnswer_isForgotten() {
        reply(bob, null);
        var stored = storedThread();
        var accepted = replies.row(thread.id(), 1).orElseThrow().id();
        threads.put(new Thread(
                stored.id(),
                stored.number(),
                stored.slug(),
                stored.categoryId(),
                stored.authorId(),
                stored.content(),
                stored.activity(),
                accepted,
                stored.createdAt(),
                stored.updatedAt(),
                stored.editedAt(),
                stored.version()));

        manage.deleteOwnReply(bob, 7, 1);

        assertThat(storedThread().acceptedReplyId()).isNull();
        assertThat(storedThread().activity().replyCount()).isZero();
    }

    @Test
    void deleteOwnReply_anotherMemberModeratorTwiceOrUnknown_isReplyNotFound() {
        reply(bob, null);

        assertCode(() -> manage.deleteOwnReply(ada, 7, 1), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.deleteOwnReply(moderator, 7, 1), ReplyErrorCode.REPLY_NOT_FOUND);
        manage.deleteOwnReply(bob, 7, 1);
        assertCode(() -> manage.deleteOwnReply(bob, 7, 1), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.deleteOwnReply(bob, 7, 5), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.deleteOwnReply(bob, 99, 1), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    // --- Mentions (FRM-05)

    private List<Object> published(String type) {
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox, org.mockito.Mockito.atLeast(0)).publish(eq("forum"), eq(type), anyInt(), payload.capture());
        return payload.getAllValues();
    }

    @Test
    void postReply_mentionedWatcher_getsTheMentionInsteadOfTheReplyNotice() {
        var carl = member("carl", false);
        subscriptions.save(ada.id(), TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);
        subscriptions.save(carl.id(), TargetType.THREAD, thread.id(), WatchLevel.WATCHING, NOW);

        var view = manage.postReply(bob, 7, "<p>@ada what do you think? @bob</p>", null);

        assertThat(view.bodyHtml()).contains("href=\"/members/ada\"").contains("href=\"/members/bob\"");
        var stored = replies.row(thread.id(), 1).orElseThrow();
        assertThat(mentions.of(MentionTarget.REPLY, stored.id())).containsExactly(ada.id());
        var created = (ReplyEvents.ReplyCreated) published(ReplyEvents.CREATED).get(0);
        assertThat(created.recipientIds()).containsExactly(carl.id());
        var mentioned = (MentionEvents.MemberMentioned)
                published(MentionEvents.MENTIONED).get(0);
        assertThat(mentioned)
                .isEqualTo(new MentionEvents.MemberMentioned(thread.id(), stored.id(), 1, bob.id(), List.of(ada.id())));
    }

    @Test
    void postReply_mentionedMemberMutedTheThread_isNotTold() {
        subscriptions.save(ada.id(), TargetType.THREAD, thread.id(), WatchLevel.MUTED, NOW);

        manage.postReply(bob, 7, "<p>@ada hi</p>", null);

        assertThat(published(MentionEvents.MENTIONED)).isEmpty();
        assertThat(mentions.of(
                        MentionTarget.REPLY,
                        replies.row(thread.id(), 1).orElseThrow().id()))
                .containsExactly(ada.id());
    }

    @Test
    void editReply_addingAndRemovingMentions_tellsOnlyTheNewMember() {
        var carl = member("carl", false);
        manage.postReply(bob, 7, "<p>@ada hi</p>", null);
        var id = replies.row(thread.id(), 1).orElseThrow().id();
        org.mockito.Mockito.clearInvocations(outbox);

        manage.editReply(bob, 7, 1, 0, "<p>@carl and @ada</p>");

        assertThat(mentions.of(MentionTarget.REPLY, id)).containsExactlyInAnyOrder(ada.id(), carl.id());
        assertThat(((MentionEvents.MemberMentioned)
                                published(MentionEvents.MENTIONED).get(0))
                        .mentionedUserIds())
                .containsExactly(carl.id());
        assertThat(published(ReplyEvents.CREATED)).isEmpty();
        org.mockito.Mockito.clearInvocations(outbox);

        manage.editReply(bob, 7, 1, 1, "<p>only @carl now</p>");

        assertThat(mentions.of(MentionTarget.REPLY, id)).containsExactly(carl.id());
        assertThat(published(MentionEvents.MENTIONED)).isEmpty();
    }
}
