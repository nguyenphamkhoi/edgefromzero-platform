package com.edgefromzero.forum.reply.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** FRM-08's hide and restore of a Reply. */
class ReplyModerationTest {

    private static final Instant CREATED = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private static Reply reply() {
        return Reply.post(
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                null,
                ReplyBody.of("<p>r</p>", "r"),
                CREATED);
    }

    @Test
    void hide_visible_isHidden_andNotAnswerable() {
        var reply = reply();

        assertThat(reply.hide(NOW)).isTrue();

        assertThat(reply.status()).isEqualTo(ReplyStatus.HIDDEN);
        assertThat(reply.answerable()).isFalse();
        assertThat(reply.updatedAt()).isEqualTo(NOW);
        assertThat(reply.version()).isZero();
        assertThat(reply.hide(NOW)).isFalse();
    }

    @Test
    void restore_hidden_isVisible_visible_changesNothing() {
        var reply = reply();
        assertThat(reply.restore(NOW)).isFalse();
        reply.hide(NOW);

        assertThat(reply.restore(NOW)).isTrue();

        assertThat(reply.status()).isEqualTo(ReplyStatus.VISIBLE);
    }

    @Test
    void hide_deleted_changesNothing() {
        var reply = reply();
        reply.deleteBy(reply.authorId(), NOW);

        assertThat(reply.hide(NOW)).isFalse();
        assertThat(reply.status()).isEqualTo(ReplyStatus.VISIBLE);
    }
}
