package com.edgefromzero.forum.reply.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.forum.thread.domain.EditWindowClosedException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplyTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private final UUID thread = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final ReplyBody body = ReplyBody.of("<p>Hi</p>", "Hi");

    private Reply reply(int number, Reply replyTo) {
        return Reply.post(UUID.randomUUID(), thread, number, author, replyTo, body, NOW);
    }

    @Test
    void post_toTheThreadOrAReply_isVisibleWithTheAnsweredNumber() {
        var first = reply(1, null);
        var second = reply(2, first);

        assertThat(first.status()).isEqualTo(ReplyStatus.VISIBLE);
        assertThat(first.replyToId()).isNull();
        assertThat(first.replyToNumber()).isNull();
        assertThat(second.replyToId()).isEqualTo(first.id());
        assertThat(second.replyToNumber()).isEqualTo(1);
        assertThat(second.createdAt()).isEqualTo(NOW);
        assertThat(second.editedAt()).isNull();
        assertThat(second.version()).isZero();
    }

    @Test
    void post_toADeletedOrForeignReply_isRefused() {
        var deleted = reply(1, null);
        deleted.deleteBy(author, NOW);
        var foreign = Reply.post(UUID.randomUUID(), UUID.randomUUID(), 1, author, null, body, NOW);

        assertThatThrownBy(() -> reply(2, deleted)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reply(2, foreign)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void body_blankText_isRejected() {
        assertThatThrownBy(() -> ReplyBody.of("<p> </p>", " ")).isInstanceOf(ReplyRejectedException.class);
        assertThatThrownBy(() -> ReplyBody.of(null, "x")).isInstanceOf(ReplyRejectedException.class);
    }

    @Test
    void editRight_authorInsideTheWindowInclusive_isAuthor() {
        var reply = reply(1, null);

        assertThat(reply.editRight(author, false, NOW.plus(Duration.ofHours(24))))
                .contains(Reply.EditRight.AUTHOR);
    }

    @Test
    void editRight_authorAfterTheWindow_isClosed_moderatorAlwaysEdits() {
        var reply = reply(1, null);
        var late = NOW.plus(Duration.ofHours(24)).plusSeconds(1);

        assertThatThrownBy(() -> reply.editRight(author, false, late)).isInstanceOf(EditWindowClosedException.class);
        assertThat(reply.editRight(UUID.randomUUID(), true, late)).contains(Reply.EditRight.MODERATOR);
        assertThat(reply.editRight(author, true, late)).contains(Reply.EditRight.AUTHOR);
    }

    @Test
    void editRight_anotherMemberOrADeletedReply_isEmpty() {
        var reply = reply(1, null);

        assertThat(reply.editRight(UUID.randomUUID(), false, NOW)).isEmpty();
        reply.deleteBy(author, NOW);
        assertThat(reply.editRight(author, true, NOW)).isEmpty();
    }

    @Test
    void edit_setsTheBodyAndMarker_notOnceDeleted() {
        var reply = reply(1, null);
        var later = NOW.plusSeconds(301);

        reply.edit(ReplyBody.of("<p>New</p>", "New"), later);

        assertThat(reply.body().text()).isEqualTo("New");
        assertThat(reply.editedAt()).isEqualTo(later);
        assertThat(reply.updatedAt()).isEqualTo(later);
        reply.deleteBy(author, later);
        assertThatThrownBy(() -> reply.edit(body, later)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deleteBy_theAuthorOnce_clearsTheBodyAndKeepsTheNumber() {
        var first = reply(1, null);
        var second = reply(2, first);

        assertThat(second.deleteBy(UUID.randomUUID(), NOW)).isFalse();
        assertThat(second.deleteBy(author, NOW)).isTrue();
        assertThat(second.deleteBy(author, NOW)).isFalse();

        assertThat(second.deleted()).isTrue();
        assertThat(second.deletedAt()).isEqualTo(NOW);
        assertThat(second.body()).isNull();
        assertThat(second.number()).isEqualTo(2);
        assertThat(second.replyToNumber()).isEqualTo(1);
        assertThat(second.answerable()).isFalse();
    }

    @Test
    void stored_raisesTheVersion() {
        var reply = reply(1, null);

        reply.stored();

        assertThat(reply.version()).isEqualTo(1);
    }
}
