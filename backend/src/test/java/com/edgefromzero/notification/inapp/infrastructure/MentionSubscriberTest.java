package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
import com.edgefromzero.notification.inapp.application.MentionNotifications;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** FRM-05 slice B2 without Spring: {@code notification.mention} turns {@code forum.member.mentioned} into MENTION. */
class MentionSubscriberTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper();
    private final FakeNotificationStore store = new FakeNotificationStore();
    private final Map<UUID, ThreadDirectory.ThreadSummary> visible = new HashMap<>();
    private final Map<UUID, MemberDirectory.Member> known = new HashMap<>();
    private final ThreadDirectory threads = new ThreadDirectory() {
        @Override
        public Optional<ThreadSummary> byNumber(long number) {
            return visible.values().stream().filter(t -> t.number() == number).findFirst();
        }

        @Override
        public Optional<ThreadSummary> byId(UUID id) {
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
    // MENTION defaults to EMAIL: the contacts know no address, so each recipient gets the row only.
    private final Notifications notifications = new Notifications(
            store,
            new ChannelDecision(new FakePreferenceStore()),
            FakeMemberContacts.of(ids -> Map.of()),
            null,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://beta.example.test");
    private final MentionSubscriber subscriber =
            new MentionSubscriber(new MentionNotifications(threads, members, notifications), mapper);

    private final UUID threadId = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carl = UUID.randomUUID();

    private EventEnvelope event(UUID thread, Integer replyNumber, UUID... mentioned) {
        var payload = mapper.createObjectNode()
                .put("threadId", thread == null ? null : thread.toString())
                .put("authorId", author.toString())
                .put("futureField", "ignored");
        if (replyNumber != null) {
            payload.put("replyId", UUID.randomUUID().toString()).put("replyNumber", replyNumber);
        } else {
            payload.putNull("replyId").putNull("replyNumber");
        }
        var ids = payload.putArray("mentionedUserIds");
        for (var id : mentioned) {
            ids.add(id.toString());
        }
        return new EventEnvelope(UUID.randomUUID(), "forum.member.mentioned", 1, NOW, "forum", payload);
    }

    private void visibleThread() {
        visible.put(
                threadId,
                new ThreadDirectory.ThreadSummary(
                        threadId, 12, "where-is-my-stop", "Where is my stop?", "q", "questions", NOW, 3));
        known.put(author, new MemberDirectory.Member(author, "ada", "Ada Lee", null, 0, Set.of("MEMBER"), null));
    }

    @Test
    void onMentioned_inAReply_notifiesEachMemberWithTitleAndReplyLink() {
        visibleThread();
        var event = event(threadId, 4, bob, carl);

        subscriber.onMentioned(event);

        assertThat(store.rows).hasSize(2);
        assertThat(store.rows).allSatisfy(row -> {
            assertThat(row.type).isEqualTo(NotificationType.MENTION);
            assertThat(row.title).isEqualTo("Ada Lee mentioned you in Where is my stop?");
            assertThat(row.link).isEqualTo("/forum/t/12/where-is-my-stop#reply-4");
            assertThat(row.sourceEventId).isEqualTo(event.eventId());
        });
        assertThat(store.rows.stream().map(row -> row.userId)).containsExactlyInAnyOrder(bob, carl);
    }

    @Test
    void onMentioned_inAFirstPost_linksTheThread() {
        visibleThread();

        subscriber.onMentioned(event(threadId, null, bob));

        assertThat(store.rows)
                .singleElement()
                .satisfies(row -> assertThat(row.link).isEqualTo("/forum/t/12/where-is-my-stop"));
    }

    @Test
    void onMentioned_sameEventTwice_writesOneNotificationPerMember() {
        visibleThread();
        var event = event(threadId, 4, bob, carl);

        subscriber.onMentioned(event);
        subscriber.onMentioned(event);

        assertThat(store.rows).hasSize(2);
    }

    @Test
    void onMentioned_authorGoneThreadHiddenOrNoOneNamed_asExpected() {
        visibleThread();
        known.clear();
        subscriber.onMentioned(event(threadId, 1, bob));
        assertThat(store.rows)
                .singleElement()
                .satisfies(row -> assertThat(row.title).startsWith("Someone mentioned you in"));

        subscriber.onMentioned(event(threadId, 1));
        subscriber.onMentioned(event(threadId, 1, author));
        subscriber.onMentioned(event(UUID.randomUUID(), 1, carl));
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void onMentioned_payloadWithoutThread_isRefused() {
        assertThatThrownBy(() -> subscriber.onMentioned(event(null, 1, bob)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.rows).isEmpty();
    }
}
