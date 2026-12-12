package com.edgefromzero.notification.inapp.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WatchedReplyNotificationsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final FakeNotificationStore store = new FakeNotificationStore();
    private final Map<UUID, ThreadDirectory.ThreadSummary> visible = new HashMap<>();
    private final Map<UUID, MemberDirectory.Member> known = new HashMap<>();
    private final List<Set<UUID>> memberCalls = new ArrayList<>();
    private final List<UUID> threadCalls = new ArrayList<>();
    private final ThreadDirectory threads = new ThreadDirectory() {
        @Override
        public Optional<ThreadSummary> byNumber(long number) {
            throw new AssertionError("not used");
        }

        @Override
        public Optional<ThreadSummary> byId(UUID id) {
            threadCalls.add(id);
            return Optional.ofNullable(visible.get(id));
        }

        @Override
        public Optional<Discussion> discussionOf(UUID postId) {
            throw new AssertionError("not used");
        }
    };
    private final MemberDirectory members = new MemberDirectory() {
        @Override
        public Map<UUID, Member> find(Set<UUID> ids) {
            memberCalls.add(ids);
            var found = new HashMap<UUID, Member>();
            ids.stream().filter(known::containsKey).forEach(id -> found.put(id, known.get(id)));
            return found;
        }

        @Override
        public Map<String, Member> findByHandles(Set<String> handles) {
            return Map.of();
        }

        @Override
        public Set<UUID> staffWith(String role) {
            return Set.of();
        }
    };
    // Every recipient is on the default DIGEST channel: a row, no email, so no address is ever asked for.
    private final Notifications notifications = new Notifications(
            store,
            new ChannelDecision(new FakePreferenceStore()),
            FakeMemberContacts.of(ids -> Map.of()),
            null,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://beta.example.test");
    private final WatchedReplyNotifications watched = new WatchedReplyNotifications(threads, members, notifications);

    private final UUID threadId = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private void threadIsVisible() {
        visible.put(
                threadId,
                new ThreadDirectory.ThreadSummary(
                        threadId, 12, "stops-and-targets", "Stops and targets", "x", "strategy", NOW, 3));
    }

    private void authorIsKnown() {
        known.put(author, new MemberDirectory.Member(author, "carl", "Carl Lee", null, 0, Set.of("MEMBER"), null));
    }

    @Test
    void replyCreated_twoRecipients_oneRowEachWithTitleAndLink() {
        threadIsVisible();
        authorIsKnown();
        var event = UUID.randomUUID();

        var written = watched.replyCreated(event, threadId, 3, author, List.of(ada, bob));

        assertThat(written).isEqualTo(2);
        assertThat(store.rows).extracting(r -> r.userId).containsExactlyInAnyOrder(ada, bob);
        assertThat(store.rows).allSatisfy(r -> {
            assertThat(r.type).isEqualTo(NotificationType.REPLY_IN_WATCHED);
            assertThat(r.title).isEqualTo("Carl Lee replied in Stops and targets");
            assertThat(r.link).isEqualTo("/forum/t/12/stops-and-targets#reply-3");
            assertThat(r.sourceEventId).isEqualTo(event);
        });
        assertThat(threadCalls).hasSize(1);
        assertThat(memberCalls).containsExactly(Set.of(author));
    }

    @Test
    void replyCreated_sameEventTwice_writesNoMoreRows() {
        threadIsVisible();
        authorIsKnown();
        var event = UUID.randomUUID();

        watched.replyCreated(event, threadId, 3, author, List.of(ada));
        var second = watched.replyCreated(event, threadId, 3, author, List.of(ada));

        assertThat(second).isZero();
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void replyCreated_noRecipients_readsNothingWritesNothing() {
        threadIsVisible();

        assertThat(watched.replyCreated(UUID.randomUUID(), threadId, 3, author, List.of()))
                .isZero();
        assertThat(watched.replyCreated(UUID.randomUUID(), threadId, 3, author, null))
                .isZero();

        assertThat(store.rows).isEmpty();
        assertThat(threadCalls).isEmpty();
        assertThat(memberCalls).isEmpty();
    }

    @Test
    void replyCreated_threadNoLongerVisible_writesNothing() {
        authorIsKnown();

        assertThat(watched.replyCreated(UUID.randomUUID(), threadId, 3, author, List.of(ada)))
                .isZero();

        assertThat(store.rows).isEmpty();
        assertThat(memberCalls).isEmpty();
    }

    @Test
    void replyCreated_authorGone_isShownAsSomeone() {
        threadIsVisible();

        watched.replyCreated(UUID.randomUUID(), threadId, 1, author, List.of(ada));

        assertThat(store.rows)
                .singleElement()
                .satisfies(r -> assertThat(r.title).isEqualTo("Someone replied in Stops and targets"));
    }
}
