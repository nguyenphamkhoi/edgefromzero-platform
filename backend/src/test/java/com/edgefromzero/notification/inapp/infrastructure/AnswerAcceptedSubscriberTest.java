package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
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
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnswerAcceptedSubscriberTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper();
    private final FakeNotificationStore store = new FakeNotificationStore();
    private final Map<UUID, ThreadDirectory.ThreadSummary> visible = new HashMap<>();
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
    // No address is asked for: ANSWER_ACCEPTED defaults to in-app (plan decision 10).
    private final Notifications notifications = new Notifications(
            store,
            new ChannelDecision(new FakePreferenceStore()),
            FakeMemberContacts.of(ids -> Map.of()),
            null,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://beta.example.test");
    private final AnswerAcceptedSubscriber subscriber = new AnswerAcceptedSubscriber(threads, notifications, mapper);

    private final UUID threadId = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private EventEnvelope event(UUID thread, UUID replyAuthor, Integer replyNumber) {
        var payload = mapper.createObjectNode()
                .put("threadId", thread == null ? null : thread.toString())
                .put("replyId", UUID.randomUUID().toString())
                .put("replyAuthorId", replyAuthor == null ? null : replyAuthor.toString())
                .put("acceptedBy", UUID.randomUUID().toString())
                .put("futureField", "ignored");
        if (replyNumber != null) {
            payload.put("replyNumber", replyNumber);
        }
        return new EventEnvelope(UUID.randomUUID(), "forum.answer.accepted", 1, NOW, "forum", payload);
    }

    private void visibleThread() {
        visible.put(
                threadId,
                new ThreadDirectory.ThreadSummary(
                        threadId, 12, "where-is-my-stop", "Where is my stop?", "q", "questions", NOW, 3));
    }

    @Test
    void onAnswerAccepted_visibleThread_notifiesTheReplysAuthorWithTitleAndLink() {
        visibleThread();
        var event = event(threadId, bob, 3);

        subscriber.onAnswerAccepted(event);

        assertThat(store.rows).hasSize(1);
        var row = store.rows.get(0);
        assertThat(row.userId).isEqualTo(bob);
        assertThat(row.type).isEqualTo(NotificationType.ANSWER_ACCEPTED);
        assertThat(row.title).isEqualTo("Your answer was accepted: Where is my stop?");
        assertThat(row.link).isEqualTo("/forum/t/12/where-is-my-stop#reply-3");
        assertThat(row.sourceEventId).isEqualTo(event.eventId());
    }

    @Test
    void onAnswerAccepted_sameEventTwice_writesOneNotification() {
        visibleThread();
        var event = event(threadId, bob, 3);

        subscriber.onAnswerAccepted(event);
        subscriber.onAnswerAccepted(event);

        assertThat(store.rows).hasSize(1);
    }

    @Test
    void onAnswerAccepted_threadNoLongerVisible_notifiesNobody() {
        subscriber.onAnswerAccepted(event(threadId, bob, 3));

        assertThat(store.rows).isEmpty();
    }

    @Test
    void onAnswerAccepted_payloadWithoutThreadAuthorOrNumber_isRefused() {
        visibleThread();

        assertThatThrownBy(() -> subscriber.onAnswerAccepted(event(null, bob, 3)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onAnswerAccepted(event(threadId, null, 3)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onAnswerAccepted(event(threadId, bob, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.rows).isEmpty();
    }
}
