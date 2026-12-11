package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Tells a Reply's author that it became the Accepted answer (FRM-07, hand-over from NTF-01): on
 * {@code forum.answer.accepted} one {@code ANSWER_ACCEPTED} notification to {@code replyAuthorId}, linking to
 * {@code /forum/t/<n>/<slug>#reply-<k>}. The title and the link come from {@code ThreadDirectory.byId}, never from the
 * event; a Thread that is no longer visible is told to nobody. {@code notify} is unique per source event, so a second
 * delivery of the same event writes nothing more.
 */
@Component
public class AnswerAcceptedSubscriber {

    public static final String NAME = "notification.answer-accepted";
    static final String TITLE = "Your answer was accepted: ";

    /** The consumer's own view of {@code forum.answer.accepted} v1 (no import from forum's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AnswerAccepted(UUID threadId, UUID replyId, Integer replyNumber, UUID replyAuthorId, UUID acceptedBy) {}

    private final ThreadDirectory threads;
    private final Notifications notifications;
    private final ObjectMapper objectMapper;

    AnswerAcceptedSubscriber(ThreadDirectory threads, Notifications notifications, ObjectMapper objectMapper) {
        this.threads = threads;
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "forum.answer.accepted", schema = "notification")
    public void onAnswerAccepted(EventEnvelope event) {
        var accepted = read(event);
        threads.byId(accepted.threadId())
                .ifPresent(thread -> notifications.notify(
                        Set.of(accepted.replyAuthorId()),
                        NotificationType.ANSWER_ACCEPTED,
                        TITLE + thread.title(),
                        "/forum/t/" + thread.number() + "/" + thread.slug() + "#reply-" + accepted.replyNumber(),
                        event.eventId()));
    }

    private AnswerAccepted read(EventEnvelope event) {
        try {
            var accepted = objectMapper.treeToValue(event.payload(), AnswerAccepted.class);
            if (accepted == null
                    || accepted.threadId() == null
                    || accepted.replyNumber() == null
                    || accepted.replyAuthorId() == null) {
                throw new IllegalArgumentException("Event " + event.eventId() + " names no thread, reply or author");
            }
            return accepted;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
