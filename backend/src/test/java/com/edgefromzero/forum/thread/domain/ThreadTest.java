package com.edgefromzero.forum.thread.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ThreadTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final UUID AUTHOR = UUID.randomUUID();

    private static ThreadContent content(String title) {
        return ThreadContent.of(title, "<p>Body</p>", "Body");
    }

    private static Thread started() {
        return Thread.start(
                UUID.randomUUID(), 42, UUID.randomUUID(), AUTHOR, content("How do I size a position?"), NOW);
    }

    @Test
    void start_newThread_isVisibleUnpinnedWithActivityAtCreation() {
        var thread = started();

        assertThat(thread.number()).isEqualTo(42);
        assertThat(thread.slug()).isEqualTo("how-do-i-size-a-position");
        assertThat(thread.activity().status()).isEqualTo(ThreadStatus.VISIBLE);
        assertThat(thread.activity().pinned()).isEqualTo(Pinned.NONE);
        assertThat(thread.activity().lastReplyAt()).isEqualTo(NOW);
        assertThat(thread.activity().replyCount()).isZero();
        assertThat(thread.editedAt()).isNull();
        assertThat(thread.solved()).isFalse();
        assertThat(thread.version()).isZero();
    }

    @Test
    void editRight_authorAtTheLastInstantOfTheWindow_isAuthor() {
        var thread = started();

        assertThat(thread.editRight(AUTHOR, false, NOW.plus(Thread.EDIT_WINDOW)))
                .contains(Thread.EditRight.AUTHOR);
    }

    @Test
    void editRight_authorOneMilliAfterTheWindow_isWindowClosed() {
        var thread = started();
        var after = NOW.plus(Thread.EDIT_WINDOW).plusMillis(1);

        assertThatThrownBy(() -> thread.editRight(AUTHOR, false, after)).isInstanceOf(EditWindowClosedException.class);
    }

    @Test
    void editRight_moderator_isModeratorForOthersAndAuthorForTheirOwn_anyTime() {
        var thread = started();
        var muchLater = NOW.plusSeconds(365L * 24 * 3600);

        assertThat(thread.editRight(UUID.randomUUID(), true, muchLater)).contains(Thread.EditRight.MODERATOR);
        assertThat(thread.editRight(AUTHOR, true, muchLater)).contains(Thread.EditRight.AUTHOR);
    }

    @Test
    void editRight_anotherMember_isNothing() {
        assertThat(started().editRight(UUID.randomUUID(), false, NOW)).isEmpty();
    }

    @Test
    void editRight_systemThreadForAMember_isNothing() {
        var system = Thread.start(UUID.randomUUID(), 1, UUID.randomUUID(), null, content("Discussion of a post"), NOW);

        assertThat(system.editRight(AUTHOR, false, NOW)).isEmpty();
        assertThat(system.editRight(AUTHOR, true, NOW)).contains(Thread.EditRight.MODERATOR);
    }

    @Test
    void edit_newTitle_followsTheSlugSetsEditedAndMovesNoActivity() {
        var thread = started();
        var later = NOW.plusSeconds(301);

        thread.edit(content("A better title for this thread"), later);

        assertThat(thread.slug()).isEqualTo("a-better-title-for-this-thread");
        assertThat(thread.editedAt()).isEqualTo(later);
        assertThat(thread.updatedAt()).isEqualTo(later);
        assertThat(thread.activity().lastReplyAt()).isEqualTo(NOW);
        assertThat(thread.number()).isEqualTo(42);
    }

    @Test
    void clearAcceptedAnswer_theAcceptedReply_clearsIt_otherReply_changesNothing() {
        var accepted = UUID.randomUUID();
        var base = started();
        var thread = new Thread(
                base.id(),
                base.number(),
                base.slug(),
                base.categoryId(),
                base.authorId(),
                base.content(),
                base.activity(),
                accepted,
                NOW,
                NOW,
                null,
                3);

        assertThat(thread.clearAcceptedAnswer(UUID.randomUUID())).isFalse();
        assertThat(thread.solved()).isTrue();
        assertThat(thread.clearAcceptedAnswer(accepted)).isTrue();
        assertThat(thread.solved()).isFalse();
        assertThat(thread.acceptedReplyId()).isNull();
        assertThat(thread.clearAcceptedAnswer(accepted)).isFalse();
    }

    @Test
    void acceptAnswer_newSameAndOtherReply_changesOnlyWhenTheReplyDiffers() {
        var thread = started();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();

        assertThat(thread.acceptAnswer(first)).isTrue();
        assertThat(thread.solved()).isTrue();
        assertThat(thread.acceptAnswer(first)).isFalse();
        assertThat(thread.acceptAnswer(second)).isTrue();
        assertThat(thread.acceptedReplyId()).isEqualTo(second);
        assertThat(thread.version()).isZero();
        assertThatThrownBy(() -> thread.acceptAnswer(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void clearAcceptedAnswer_withoutReply_clearsWhateverIsSet_onceOnly() {
        var thread = started();

        assertThat(thread.clearAcceptedAnswer()).isFalse();
        thread.acceptAnswer(UUID.randomUUID());
        assertThat(thread.clearAcceptedAnswer()).isTrue();
        assertThat(thread.solved()).isFalse();
        assertThat(thread.clearAcceptedAnswer()).isFalse();
    }

    @Test
    void stored_raisesTheVersion() {
        var thread = started();

        thread.stored();

        assertThat(thread.version()).isEqualTo(1);
    }
}
