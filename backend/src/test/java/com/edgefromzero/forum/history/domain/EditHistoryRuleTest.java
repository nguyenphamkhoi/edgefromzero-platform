package com.edgefromzero.forum.history.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EditHistoryRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant BOUNDARY = NOW.plus(Duration.ofMinutes(5));

    private static Thread thread() {
        return Thread.start(
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ThreadContent.of("How do I size a position?", "<p>Old</p>", "Old"),
                NOW);
    }

    private static Reply reply() {
        return Reply.post(
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                null,
                ReplyBody.of("<p>Old</p>", "Old"),
                NOW);
    }

    @Test
    void keepsRevision_atFiveMinutes_isFalse_aMomentLater_isTrue() {
        assertThat(EditHistoryRule.keepsRevision(NOW, NOW)).isFalse();
        assertThat(EditHistoryRule.keepsRevision(NOW, BOUNDARY)).isFalse();
        assertThat(EditHistoryRule.keepsRevision(NOW, BOUNDARY.plusNanos(1))).isTrue();
    }

    @Test
    void threadEdit_atTheBoundary_changesTheContentWithoutMarkerOrRevision() {
        var thread = thread();

        var keep = thread.edit(ThreadContent.of("A better title for this", "<p>New</p>", "New"), BOUNDARY);

        assertThat(keep).isFalse();
        assertThat(thread.content().bodyHtml()).isEqualTo("<p>New</p>");
        assertThat(thread.slug()).isEqualTo("a-better-title-for-this");
        assertThat(thread.editedAt()).isNull();
        assertThat(thread.updatedAt()).isEqualTo(BOUNDARY);
    }

    @Test
    void threadEdit_afterTheBoundary_setsTheMarkerAndAsksForARevision() {
        var thread = thread();
        var later = BOUNDARY.plusMillis(1);

        var keep = thread.edit(ThreadContent.of("A better title for this", "<p>New</p>", "New"), later);

        assertThat(keep).isTrue();
        assertThat(thread.editedAt()).isEqualTo(later);
    }

    @Test
    void threadEdit_changingNothing_movesNothing() {
        var thread = thread();
        var later = NOW.plus(Duration.ofHours(1));

        var keep = thread.edit(ThreadContent.of("How do I size a position?", "<p>Old</p>", "Old"), later);

        assertThat(keep).isFalse();
        assertThat(thread.editedAt()).isNull();
        assertThat(thread.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void replyEdit_atAndAfterTheBoundary_setsTheMarkerOnlyAfter() {
        var early = reply();
        var late = reply();

        assertThat(early.edit(ReplyBody.of("<p>New</p>", "New"), BOUNDARY)).isFalse();
        assertThat(early.editedAt()).isNull();
        assertThat(early.body().text()).isEqualTo("New");
        assertThat(late.edit(ReplyBody.of("<p>New</p>", "New"), BOUNDARY.plusSeconds(1)))
                .isTrue();
        assertThat(late.editedAt()).isEqualTo(BOUNDARY.plusSeconds(1));
    }

    @Test
    void replyEdit_changingNothing_movesNothing() {
        var reply = reply();

        assertThat(reply.edit(ReplyBody.of("<p>Old</p>", "Old"), NOW.plus(Duration.ofHours(1))))
                .isFalse();
        assertThat(reply.editedAt()).isNull();
        assertThat(reply.updatedAt()).isEqualTo(NOW);
    }
}
