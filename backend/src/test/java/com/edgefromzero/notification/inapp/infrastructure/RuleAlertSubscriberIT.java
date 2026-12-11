package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * JRN-13 slice B2 against PostgreSQL (skipped without Docker): {@code notification.rule-alert} writes one
 * {@code RULE_ALERT} row per event, also when delivered twice ({@code notifications_source_uq} and the inbox).
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RuleAlertSubscriberIT extends PostgresTestBase {

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    @Test
    void onRuleBreached_deliveredTwice_writesOneInAppNotificationWithTheLink() {
        var ada = UUID.randomUUID();
        var trade = UUID.randomUUID();
        var payload = mapper.createObjectNode()
                .put("alertId", UUID.randomUUID().toString())
                .put("userId", ada.toString())
                .put("tradeId", trade.toString())
                .put("rule", "MAX_PER_DAY")
                .put("limit", 3);
        var event =
                new EventEnvelope(UUID.randomUUID(), "journal.rule.breached", 1, clock.instant(), "journal", payload);

        events.deliverTo(RuleAlertSubscriber.NAME, event);
        events.deliverTo(RuleAlertSubscriber.NAME, event);

        var rows = jdbc.queryForList(
                "SELECT type, title, link, source_event_id FROM notification.notifications WHERE user_id = ?", ada);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get("type")).isEqualTo("RULE_ALERT");
            assertThat(row.get("title")).isEqualTo("Rule alert: more than 3 trades today");
            assertThat(row.get("link")).isEqualTo("/journal/trades/" + trade);
            assertThat(row.get("source_event_id")).isEqualTo(event.eventId());
        });
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.email_deliveries WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.inbox_events WHERE event_id = ?",
                        Integer.class,
                        event.eventId()))
                .isEqualTo(1);
    }
}
