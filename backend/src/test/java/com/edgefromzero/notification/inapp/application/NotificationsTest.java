package com.edgefromzero.notification.inapp.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String LINK = "/forum/t/12/stops-and-targets#reply-3";

    private final FakeNotificationStore store = new FakeNotificationStore();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final FakePreferenceStore preferences = new FakePreferenceStore();
    private final Map<UUID, String> addresses = new HashMap<>();
    private final List<Set<UUID>> contactCalls = new ArrayList<>();
    private final MemberContacts contacts = FakeMemberContacts.of(ids -> {
        contactCalls.add(ids);
        var found = new HashMap<UUID, String>();
        ids.stream().filter(addresses::containsKey).forEach(id -> found.put(id, addresses.get(id)));
        return found;
    });
    // No address is known in these tests, so the email delivery is never reached (NotificationPreferencesIT covers it).
    private final Notifications notifications = new Notifications(
            store, new ChannelDecision(preferences), contacts, null, clock, "https://beta.example.test/");
    private final MyNotifications mine = new MyNotifications(store, clock);
    private final NotificationCleanup cleanup = new NotificationCleanup(store, clock);
    private final NotificationErasure erasure = new NotificationErasure(store);
    private final NotificationExport export = new NotificationExport(store);

    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private UUID notifyAda(NotificationType type, String title) {
        var event = UUID.randomUUID();
        notifications.notify(Set.of(ada), type, title, LINK, event);
        return event;
    }

    // notify

    @Test
    void notify_twoRecipients_writesOneRowEach() {
        var written = notifications.notify(
                Set.of(ada, bob),
                NotificationType.ANSWER_ACCEPTED,
                "Your answer was accepted",
                LINK,
                UUID.randomUUID());

        assertThat(written).isEqualTo(2);
        assertThat(store.rows).extracting(r -> r.userId).containsExactlyInAnyOrder(ada, bob);
        assertThat(store.rows).allSatisfy(r -> {
            assertThat(r.type).isEqualTo(NotificationType.ANSWER_ACCEPTED);
            assertThat(r.link).isEqualTo(LINK);
            assertThat(r.createdAt).isEqualTo(NOW);
        });
    }

    @Test
    void notify_channelOff_writesNoRowAndAsksForNoAddress() {
        preferences.upsert(ada, PreferenceType.ANSWER_ACCEPTED, Channel.OFF, NOW);

        var written = notifications.notify(
                Set.of(ada, bob), NotificationType.ANSWER_ACCEPTED, "Accepted", LINK, UUID.randomUUID());

        assertThat(written).isEqualTo(1);
        assertThat(store.rows).extracting(r -> r.userId).containsExactly(bob);
        assertThat(contactCalls).isEmpty();
        assertThat(preferences.batchedReads).isEqualTo(1);
    }

    @Test
    void notify_everyRecipientOff_writesNothing() {
        preferences.upsert(ada, PreferenceType.MENTION, Channel.OFF, NOW);

        assertThat(notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, UUID.randomUUID()))
                .isZero();
        assertThat(store.rows).isEmpty();
    }

    @Test
    void notify_inAppAndDigest_writeTheRowOnly() {
        preferences.upsert(ada, PreferenceType.MENTION, Channel.IN_APP, NOW);
        preferences.upsert(bob, PreferenceType.MENTION, Channel.DIGEST, NOW);

        notifications.notify(Set.of(ada, bob), NotificationType.MENTION, "x", LINK, UUID.randomUUID());

        assertThat(store.rows).hasSize(2);
        assertThat(contactCalls).isEmpty();
    }

    @Test
    void notify_emailWithoutAnAddress_writesTheRowOnlyAfterOneBatchedLookup() {
        // MENTION defaults to EMAIL; neither Member has a verified, live address.
        notifications.notify(Set.of(ada, bob), NotificationType.MENTION, "x", LINK, UUID.randomUUID());

        assertThat(store.rows).hasSize(2);
        assertThat(contactCalls).containsExactly(Set.of(ada, bob));
    }

    @Test
    void notify_emailSameEventAgain_asksForNoAddress() {
        var event = UUID.randomUUID();
        notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, event);

        notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, event);

        assertThat(contactCalls).hasSize(1);
    }

    @Test
    void notify_sameEventTwice_writesNothingMore() {
        var event = UUID.randomUUID();

        notifications.notify(Set.of(ada), NotificationType.MENTION, "You were mentioned", LINK, event);
        var second =
                notifications.notify(Set.of(ada, bob), NotificationType.MENTION, "You were mentioned", LINK, event);

        assertThat(second).isEqualTo(1); // only bob is new
        assertThat(store.rows).hasSize(2);
    }

    @Test
    void notify_sameEventOtherType_isAnotherRow() {
        var event = UUID.randomUUID();

        notifications.notify(Set.of(ada), NotificationType.MENTION, "You were mentioned", LINK, event);
        notifications.notify(Set.of(ada), NotificationType.REPLY_IN_WATCHED, "New reply", LINK, event);

        assertThat(store.rows).hasSize(2);
    }

    @Test
    void notify_longTitle_isCutWithAnEllipsis() {
        notifyAda(NotificationType.REPORT_OUTCOME, "t".repeat(300));

        assertThat(store.rows.get(0).title).hasSize(200).endsWith("…");
    }

    @Test
    void notify_noRecipients_writesNothing() {
        assertThat(notifications.notify(Set.of(), NotificationType.MODERATION_QUEUE, "Queue", LINK, UUID.randomUUID()))
                .isZero();
        assertThat(notifications.notify(null, NotificationType.MODERATION_QUEUE, "Queue", LINK, UUID.randomUUID()))
                .isZero();
        assertThat(store.rows).isEmpty();
    }

    @Test
    void notify_absoluteOrProtocolRelativeLink_isRefused() {
        assertThatThrownBy(() -> notifications.notify(
                        Set.of(ada), NotificationType.MENTION, "x", "https://evil.example", UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> notifications.notify(
                        Set.of(ada), NotificationType.MENTION, "x", "//evil.example", UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.rows).isEmpty();
    }

    @Test
    void notify_missingTypeSourceTitleOrRecipient_isRefused() {
        assertThatThrownBy(() -> notifications.notify(Set.of(ada), null, "x", LINK, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> notifications.notify(Set.of(ada), NotificationType.MENTION, " ", LINK, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        var withNull = new HashSet<UUID>(Arrays.asList(ada, null));
        assertThatThrownBy(() -> notifications.notify(withNull, NotificationType.MENTION, "x", LINK, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // the Member's list, count and marks

    @Test
    void list_unreadOnly_keepsTheUnreadNewestFirst() {
        notifyAda(NotificationType.MENTION, "first");
        store.rows.get(0).createdAt = NOW.minusSeconds(60);
        notifyAda(NotificationType.MENTION, "second");
        notifications.notify(Set.of(bob), NotificationType.MENTION, "bob's", LINK, UUID.randomUUID());
        mine.markNotificationRead(ada, store.rows.get(0).id);

        var all = mine.listMyNotifications(ada, false, 0, 10);
        var unread = mine.listMyNotifications(ada, true, 0, 10);

        assertThat(all.items()).extracting(NotificationView::title).containsExactly("second", "first");
        assertThat(all.items()).extracting(NotificationView::read).containsExactly(false, true);
        assertThat(all.total()).isEqualTo(2);
        assertThat(unread.items()).extracting(NotificationView::title).containsExactly("second");
        assertThat(unread.total()).isEqualTo(1);
        assertThat(mine.countMyUnreadNotifications(ada).count()).isEqualTo(1);
    }

    @Test
    void list_pageOutOfRange_isValidationFailed() {
        for (var bad : new int[][] {{-1, 10}, {0, 0}, {0, 101}}) {
            assertThatThrownBy(() -> mine.listMyNotifications(ada, false, bad[0], bad[1]))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
        assertThat(mine.listMyNotifications(ada, false, 0, 100).items()).isEmpty();
    }

    @Test
    void markRead_twice_keepsTheFirstReadTime() {
        notifyAda(NotificationType.MENTION, "x");
        var row = store.rows.get(0);
        mine.markNotificationRead(ada, row.id);
        row.readAt = NOW.minus(Duration.ofMinutes(5));

        mine.markNotificationRead(ada, row.id);

        assertThat(row.readAt).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
    }

    @Test
    void markRead_anotherMembersOrUnknownRow_isNotFound() {
        notifyAda(NotificationType.MENTION, "x");
        var adasRow = store.rows.get(0).id;

        for (var attempt : new Runnable[] {
            () -> mine.markNotificationRead(bob, adasRow), () -> mine.markNotificationRead(ada, UUID.randomUUID())
        }) {
            assertThatThrownBy(attempt::run)
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        }
        assertThat(store.rows.get(0).readAt).isNull();
    }

    @Test
    void markAll_marksOnlyTheMembersUnreadRows_secondCallMarksNone() {
        notifyAda(NotificationType.MENTION, "a");
        notifyAda(NotificationType.MENTION, "b");
        notifications.notify(Set.of(bob), NotificationType.MENTION, "bob's", LINK, UUID.randomUUID());

        assertThat(mine.markAllNotificationsRead(ada).marked()).isEqualTo(2);
        assertThat(mine.markAllNotificationsRead(ada).marked()).isZero();
        assertThat(mine.countMyUnreadNotifications(bob).count()).isEqualTo(1);
    }

    // clean-up, erasure, export

    @Test
    void cleanup_deletesRowsOlderThan180DaysInBatchesUntilALastSmallOne() {
        for (var i = 0; i < 2 * NotificationCleanup.BATCH + 5; i++) {
            notifyAda(NotificationType.MENTION, "old " + i);
        }
        store.rows.forEach(r -> r.createdAt = NOW.minus(Duration.ofDays(181)));
        notifyAda(NotificationType.MENTION, "fresh");

        assertThat(cleanup.cleanup()).isEqualTo(2L * NotificationCleanup.BATCH + 5);
        assertThat(store.deleteBatches).containsExactly(NotificationCleanup.BATCH, NotificationCleanup.BATCH, 5);
        assertThat(store.lastCutoff).isEqualTo(NOW.minus(Duration.ofDays(180)));
        assertThat(store.rows).extracting(r -> r.title).containsExactly("fresh");
        assertThat(cleanup.cleanup()).isZero();
    }

    @Test
    void erasure_deletesOnlyThatMembersRows_andExportListsTheirs() {
        notifyAda(NotificationType.MENTION, "ada's");
        notifications.notify(Set.of(bob), NotificationType.ANSWER_ACCEPTED, "bob's", LINK, UUID.randomUUID());

        assertThat(export.notificationsOf(bob)).singleElement().satisfies(n -> {
            assertThat(n.type()).isEqualTo(NotificationType.ANSWER_ACCEPTED);
            assertThat(n.title()).isEqualTo("bob's");
            assertThat(n.readAt()).isNull();
        });
        assertThat(erasure.eraseOf(ada)).isEqualTo(1);
        assertThat(erasure.eraseOf(ada)).isZero();
        assertThat(store.rows).extracting(r -> r.userId).containsExactly(bob);
    }
}
