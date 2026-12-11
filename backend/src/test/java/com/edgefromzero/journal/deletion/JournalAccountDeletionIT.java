package com.edgefromzero.journal.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.account.application.ExportedTradingAccount;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.instrument.application.ExportedInstrument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Decision 32 against PostgreSQL: {@code journal.account-deletion} deletes every journal row of a deleted account, once
 * (the inbox blocks a second run), and leaves other members' rows; {@code JournalDataExporter} returns the owner's
 * accounts and Instruments only, without the login hash.
 */
class JournalAccountDeletionIT extends JournalIntegrationTest {

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    private void account(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", name)
                .put("platform", "MT5")
                .put("kind", "LIVE")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "500");
        send(post("/api/v1/journal/accounts"), member(owner), body).andExpect(status().isCreated());
    }

    private int rows(String table, UUID owner) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, owner);
    }

    private EventEnvelope deleted(UUID owner) {
        var payload = mapper.createObjectNode().put("userId", owner.toString());
        return new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
    }

    @Test
    void onDeleted_deletesEveryJournalRowOfTheAccountOnce_othersKeepTheirs() throws Exception {
        account(ada, "Ada main");
        account(bob, "Bob main");
        var event = deleted(ada);

        events.deliverTo(JournalAccountDeletion.NAME, event);
        account(ada, "Ada again"); // the inbox row keeps a second delivery from running
        events.deliverTo(JournalAccountDeletion.NAME, event);

        assertThat(rows("trading_accounts", ada)).isEqualTo(1);
        assertThat(rows("instruments", ada)).isEqualTo(7);
        assertThat(rows("trading_accounts", bob)).isEqualTo(1);
        assertThat(rows("instruments", bob)).isEqualTo(7);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.inbox_events WHERE event_id = ? AND subscriber = ?",
                        Integer.class,
                        event.eventId(),
                        JournalAccountDeletion.NAME))
                .isEqualTo(1);
    }

    @Test
    void onDeleted_secondEventForTheSameAccount_findsNothingToDelete() throws Exception {
        account(ada, "Ada main");

        events.deliverTo(JournalAccountDeletion.NAME, deleted(ada));
        events.deliverTo(JournalAccountDeletion.NAME, deleted(ada));

        assertThat(rows("trading_accounts", ada)).isZero();
        assertThat(rows("instruments", ada)).isZero();
    }

    @Test
    void onDeleted_withoutUserId_isRefused() {
        var event = new EventEnvelope(
                UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", mapper.createObjectNode());

        assertThatThrownBy(() -> events.deliverTo(JournalAccountDeletion.NAME, event))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @SuppressWarnings("unchecked")
    @Test
    void export_holdsTheOwnersAccountsAndInstrumentsOnly() throws Exception {
        account(ada, "Ada main");
        account(bob, "Bob main");
        jdbc.update("UPDATE journal.trading_accounts SET login_number_hash = ? WHERE user_id = ?", "b".repeat(64), ada);
        send(get("/api/v1/journal/instruments"), member(ada), null).andExpect(status().isOk());

        var data = (Map<String, Object>) exporter.export(ada).data();

        var accounts = (List<ExportedTradingAccount>) data.get("accounts");
        assertThat(accounts).extracting(ExportedTradingAccount::name).containsExactly("Ada main");
        assertThat(accounts.get(0).startingBalance()).isEqualTo("500");
        assertThat(mapper.writeValueAsString(data))
                .doesNotContain("b".repeat(64))
                .doesNotContain("Bob main");
        assertThat((List<ExportedInstrument>) data.get("instruments"))
                .hasSize(7)
                .allSatisfy(i -> assertThat(i.fromDefaults()).isTrue());
    }
}
