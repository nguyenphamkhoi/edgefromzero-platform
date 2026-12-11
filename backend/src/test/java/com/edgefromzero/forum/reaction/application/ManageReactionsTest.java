package com.edgefromzero.forum.reaction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ForumWriters;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ManageReactionsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeReactionStore reactions;
    private FakeThreadStore threads;
    private FakeReplyStore replies;
    private FakeMemberDirectory members;
    private ManageReactions manage;
    private UUID ada;
    private UUID bob;
    private Thread thread;
    private Reply reply;

    @BeforeEach
    void setUp() {
        reactions = new FakeReactionStore();
        threads = new FakeThreadStore();
        replies = new FakeReplyStore();
        members = new FakeMemberDirectory();
        manage = new ManageReactions(
                reactions,
                threads,
                replies,
                new ForumWriters(members),
                new PostReactions(reactions),
                Clock.fixed(NOW, ZoneOffset.UTC));
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
        members.add(ada, "ada");
        members.add(bob, "bob");
        thread = Thread.start(
                UUID.randomUUID(),
                7,
                UUID.randomUUID(),
                ada,
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                NOW.minusSeconds(3600));
        threads.put(thread);
        reply = Reply.post(UUID.randomUUID(), thread.id(), 1, bob, null, ReplyBody.of("<p>r</p>", "r"), NOW);
        replies.put(reply);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private void setThread(boolean locked, ThreadStatus status) {
        var a = thread.activity();
        threads.put(FakeThreadStore.with(
                thread,
                new Thread.Activity(
                        status, Pinned.NONE, locked, a.replyCount(), a.lastReplyAt(), a.viewCount(), a.postId())));
    }

    @Test
    void toggleThreadReaction_onThenOff_addsTheRowThenDeletesIt() {
        var on = manage.toggleThreadReaction(bob, 7, "heart");

        assertThat(on.counts().heart()).isEqualTo(1);
        assertThat(on.mine()).isEqualTo(List.of("heart"));
        assertThat(reactions.rows())
                .isEqualTo(Map.of(new Reaction(ReactionTarget.THREAD, thread.id(), bob, ReactionKind.HEART), NOW));

        var off = manage.toggleThreadReaction(bob, 7, "heart");

        assertThat(off).isEqualTo(ReactionsView.none());
        assertThat(reactions.rows()).isEmpty();
    }

    @Test
    void toggleThreadReaction_severalKinds_eachOnceAndAnotherMembersStayCounted() {
        var cy = UUID.randomUUID();
        members.add(cy, "cy");
        manage.toggleThreadReaction(cy, 7, "heart");

        manage.toggleThreadReaction(bob, 7, "laugh");
        var view = manage.toggleThreadReaction(bob, 7, "heart");

        assertThat(view.counts()).isEqualTo(new ReactionCounts(0, 2, 0, 0, 1));
        assertThat(view.mine()).isEqualTo(List.of("heart", "laugh"));
        var cyView = manage.toggleThreadReaction(cy, 7, "heart");
        assertThat(cyView.counts()).isEqualTo(new ReactionCounts(0, 1, 0, 0, 1));
        assertThat(cyView.mine()).isEmpty();
    }

    @Test
    void toggleThreadReaction_ownThread_isOwnPostReaction() {
        assertCode(() -> manage.toggleThreadReaction(ada, 7, "heart"), ReactionErrorCode.OWN_POST_REACTION);
        assertThat(reactions.rows()).isEmpty();
    }

    @Test
    void toggleThreadReaction_systemThread_takesReactionsFromEveryone() {
        var system = Thread.start(
                UUID.randomUUID(),
                8,
                UUID.randomUUID(),
                null,
                ThreadContent.of("Discussion: a blog post", "<p>t</p>", "t"),
                NOW);
        threads.put(system);

        assertThat(manage.toggleThreadReaction(ada, 8, "bulb").counts().bulb()).isEqualTo(1);
    }

    @Test
    void toggleThreadReaction_lockedThread_stillTakesReactions() {
        setThread(true, ThreadStatus.VISIBLE);

        assertThat(manage.toggleThreadReaction(bob, 7, "target").mine()).isEqualTo(List.of("target"));
    }

    @Test
    void toggleThreadReaction_hiddenOrUnknownThread_isThreadNotFound() {
        assertCode(() -> manage.toggleThreadReaction(bob, 404, "heart"), ThreadErrorCode.THREAD_NOT_FOUND);
        setThread(false, ThreadStatus.HIDDEN);
        assertCode(() -> manage.toggleThreadReaction(bob, 7, "heart"), ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void toggleThreadReaction_unknownKind_isValidationFailed() {
        assertCode(() -> manage.toggleThreadReaction(bob, 7, "fire"), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> manage.toggleThreadReaction(bob, 7, null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void toggleThreadReaction_mutedOrGoneMember_isRefused() {
        members.put(
                new MemberDirectory.Member(bob, "bob", "Bob", null, 0, Set.of("MEMBER"), NOW.plus(Duration.ofDays(1))));
        assertCode(() -> manage.toggleThreadReaction(bob, 7, "heart"), ThreadErrorCode.MEMBER_MUTED);
        assertCode(() -> manage.toggleThreadReaction(UUID.randomUUID(), 7, "heart"), CommonErrorCode.FORBIDDEN);
        assertThat(reactions.rows()).isEmpty();
    }

    @Test
    void toggleReplyReaction_onThenOff_onTheReplyOnly() {
        var on = manage.toggleReplyReaction(ada, 7, 1, "thumbs_up");

        assertThat(on.counts().thumbs_up()).isEqualTo(1);
        assertThat(on.mine()).isEqualTo(List.of("thumbs_up"));
        assertThat(reactions.rows().keySet())
                .containsExactly(new Reaction(ReactionTarget.REPLY, reply.id(), ada, ReactionKind.THUMBS_UP));

        assertThat(manage.toggleReplyReaction(ada, 7, 1, "thumbs_up")).isEqualTo(ReactionsView.none());
        assertThat(reactions.rows()).isEmpty();
    }

    @Test
    void toggleReplyReaction_ownReply_isOwnPostReaction() {
        assertCode(() -> manage.toggleReplyReaction(bob, 7, 1, "heart"), ReactionErrorCode.OWN_POST_REACTION);
    }

    @Test
    void toggleReplyReaction_unknownDeletedOrHiddenReply_isReplyNotFound() {
        assertCode(() -> manage.toggleReplyReaction(ada, 7, 9, "heart"), ReplyErrorCode.REPLY_NOT_FOUND);
        var hidden = Reply.post(UUID.randomUUID(), thread.id(), 2, bob, null, ReplyBody.of("<p>h</p>", "h"), NOW);
        replies.setStatus(hidden, ReplyStatus.HIDDEN);
        assertCode(() -> manage.toggleReplyReaction(ada, 7, 2, "heart"), ReplyErrorCode.REPLY_NOT_FOUND);
        reply.deleteBy(bob, NOW);
        replies.put(reply);
        assertCode(() -> manage.toggleReplyReaction(ada, 7, 1, "heart"), ReplyErrorCode.REPLY_NOT_FOUND);
        assertCode(() -> manage.toggleReplyReaction(ada, 404, 1, "heart"), ThreadErrorCode.THREAD_NOT_FOUND);
    }
}
