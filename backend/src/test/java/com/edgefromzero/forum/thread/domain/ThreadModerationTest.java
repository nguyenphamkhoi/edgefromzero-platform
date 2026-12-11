package com.edgefromzero.forum.thread.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** FRM-08's aggregate methods: pin, lock, move, hide and restore, each answering whether it changed anything. */
class ThreadModerationTest {

    private static final Instant CREATED = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private Thread thread;
    private UUID category;

    @BeforeEach
    void setUp() {
        category = UUID.randomUUID();
        thread = Thread.start(
                UUID.randomUUID(),
                5,
                category,
                UUID.randomUUID(),
                ThreadContent.of("How much do you risk?", "<p>t</p>", "t"),
                CREATED);
    }

    @Test
    void pin_newScope_changesPinAndUpdatedAtOnly() {
        assertThat(thread.pin(Pinned.GLOBAL, NOW)).isTrue();

        assertThat(thread.activity().pinned()).isEqualTo(Pinned.GLOBAL);
        assertThat(thread.updatedAt()).isEqualTo(NOW);
        assertThat(thread.editedAt()).isNull();
        assertThat(thread.version()).isZero();
        assertThat(thread.activity().lastReplyAt()).isEqualTo(CREATED);
    }

    @Test
    void pin_sameScope_changesNothing() {
        assertThat(thread.pin(Pinned.NONE, NOW)).isFalse();
        assertThat(thread.updatedAt()).isEqualTo(CREATED);
    }

    @Test
    void lock_andUnlock_answerWhetherTheyChanged() {
        assertThat(thread.lock(true, NOW)).isTrue();
        assertThat(thread.activity().locked()).isTrue();
        assertThat(thread.lock(true, NOW)).isFalse();
        assertThat(thread.lock(false, NOW)).isTrue();
        assertThat(thread.activity().locked()).isFalse();
    }

    @Test
    void moveTo_otherCategory_changesCategory_sameCategory_changesNothing() {
        assertThat(thread.moveTo(category, NOW)).isFalse();
        var other = UUID.randomUUID();

        assertThat(thread.moveTo(other, NOW)).isTrue();

        assertThat(thread.categoryId()).isEqualTo(other);
        assertThat(thread.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void hide_visible_isHidden_thenOnlyRestoreChangesIt() {
        assertThat(thread.restore(NOW)).isFalse();
        assertThat(thread.hide(NOW)).isTrue();
        assertThat(thread.activity().status()).isEqualTo(ThreadStatus.HIDDEN);
        assertThat(thread.hide(NOW)).isFalse();

        assertThat(thread.restore(NOW)).isTrue();
        assertThat(thread.activity().status()).isEqualTo(ThreadStatus.VISIBLE);
    }

    @Test
    void hideAndRestore_pendingApproval_changeNothing() {
        var a = thread.activity();
        var pending = new Thread(
                thread.id(),
                thread.number(),
                thread.slug(),
                category,
                thread.authorId(),
                thread.content(),
                new Thread.Activity(ThreadStatus.PENDING_APPROVAL, Pinned.NONE, false, 0, a.lastReplyAt(), 0, null),
                null,
                CREATED,
                CREATED,
                null,
                0);

        assertThat(pending.hide(NOW)).isFalse();
        assertThat(pending.restore(NOW)).isFalse();
        assertThat(pending.activity().status()).isEqualTo(ThreadStatus.PENDING_APPROVAL);
    }

    @Test
    void discussion_postIdSet_isTrue() {
        assertThat(thread.discussion()).isFalse();
        var a = thread.activity();
        var discussion = new Thread(
                thread.id(),
                thread.number(),
                thread.slug(),
                category,
                null,
                thread.content(),
                new Thread.Activity(a.status(), a.pinned(), a.locked(), 0, a.lastReplyAt(), 0, UUID.randomUUID()),
                null,
                CREATED,
                CREATED,
                null,
                0);

        assertThat(discussion.discussion()).isTrue();
    }
}
