package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.rule-alert} (JRN-13 slice B2, ARCHITECTURE 6.4): on {@code journal.rule.breached} one
 * {@code RULE_ALERT} notification to {@code userId} with a fixed title from the rule and its limit
 * ({@link NotificationTitle#ruleAlert}) and the link {@code /journal/trades/<tradeId>}; the event carries no journal
 * content (decision 27). Transactional with its inbox row, and {@code notify} is unique per source event, so a second
 * delivery writes nothing more. {@code RULE_ALERT} is in-app only (Phase 2 plan decision 10).
 */
@Component
public class RuleAlertSubscriber {

    public static final String NAME = "notification.rule-alert";

    /** The consumer's own view of {@code journal.rule.breached} v1 (no import from journal's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RuleBreached(UUID alertId, UUID userId, UUID tradeId, String rule, Integer limit) {}

    private final Notifications notifications;
    private final ObjectMapper objectMapper;

    RuleAlertSubscriber(Notifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "journal.rule.breached", schema = "notification")
    public void onRuleBreached(EventEnvelope event) {
        var breached = read(event);
        notifications.notify(
                Set.of(breached.userId()),
                NotificationType.RULE_ALERT,
                NotificationTitle.ruleAlert(breached.rule(), breached.limit()),
                "/journal/trades/" + breached.tradeId(),
                event.eventId());
    }

    private RuleBreached read(EventEnvelope event) {
        try {
            var breached = objectMapper.treeToValue(event.payload(), RuleBreached.class);
            if (breached == null
                    || breached.userId() == null
                    || breached.tradeId() == null
                    || breached.rule() == null
                    || breached.limit() == null) {
                throw new IllegalArgumentException("Event " + event.eventId() + " names no member, trade or rule");
            }
            return breached;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
