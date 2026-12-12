package com.edgefromzero.journal.weeklyreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.weeklyreview.application.DueWeeklyReviews;
import com.edgefromzero.journal.weeklyreview.application.ExportedWeeklyReview;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * JRN-11 against PostgreSQL: the job {@code journal.weekly-review} as at a fixed instant before and after local Monday
 * 06:00 (UTC and Los Angeles), its outbox row and a second run creating nothing; each endpoint's success, validation,
 * forbidden, not-found and conflict cases; another member's review answering {@code 404}, also for an Administrator;
 * the snapshot (a deleted best Trade shows as gone); the data export and the account deletion.
 */
class WeeklyReviewsIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades";
    private static final String REVIEWS = "/api/v1/journal/weekly-reviews";
    /** Wednesday of 2026-W40 (28 September to 5 October 2026), 10:00 UTC. */
    private static final Instant W40_WEDNESDAY = Instant.parse("2026-09-30T10:00:00Z");

    @Autowired
    private DueWeeklyReviews due;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    private record Book(UUID account, UUID instrument) {}

    private Book book(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "USD " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                return new Book(accountId, id(item));
            }
        }
        throw new AssertionError("No XAUUSD");
    }

    /** A Trade entered at {@code openedAt} and closed 30 minutes later (2000 entry, 1990 SL: 2010 is +1 R). */
    private UUID closed(UUID owner, Book book, Instant openedAt, String exitPrice) throws Exception {
        ObjectNode body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", "CLOSED")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", openedAt.toString())
                .put("entryPrice", "2000.00")
                .put("size", "1")
                .put("initialSl", "1990.00");
        body.putArray("exits")
                .addObject()
                .put("exitedAt", openedAt.plusSeconds(1800).toString())
                .put("price", exitPrice)
                .put("size", "1");
        body.putArray("tags");
        return id(read(send(post(TRADES), member(owner), body).andExpect(status().isCreated())));
    }

    private JsonNode create(UUID owner, String isoWeek) throws Exception {
        var body = mapper.createObjectNode().put("isoWeek", isoWeek);
        return read(send(post(REVIEWS), member(owner), body).andExpect(status().isCreated()));
    }

    private ObjectNode edit(String notes, String focus, boolean completed, long version) {
        return mapper.createObjectNode()
                .put("notes", notes)
                .put("focusNextWeek", focus)
                .put("completed", completed)
                .put("version", version);
    }

    private ObjectNode version(long version) {
        return mapper.createObjectNode().put("version", version);
    }

    private List<Map<String, Object>> outbox(UUID owner) {
        return jdbc.queryForList(
                "SELECT event_type, event_version, payload::text AS payload FROM journal.outbox_events"
                        + " WHERE event_type = 'journal.weekly-review.due' AND payload ->> 'userId' = ?",
                owner.toString());
    }

    private void profileIn(UUID owner, String zone) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level, time_zone)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Wren', 'ACTIVE', ?, 0, ?)",
                owner,
                now,
                now,
                "weekly-" + suffix + "@example.com",
                "wr_" + suffix,
                now,
                zone);
    }

    // --- the job

    @Test
    void job_beforeAndAfterMonday0600Utc_createsThePreviousWeekOnceWithItsEvent() throws Exception {
        var book = book(ada);
        var win = closed(ada, book, W40_WEDNESDAY, "2020.00"); // +2 R
        var loss = closed(ada, book, W40_WEDNESDAY.plusSeconds(7200), "1990.00"); // -1 R

        due.run(Instant.parse("2026-10-05T05:59:00Z"));
        send(get(REVIEWS + "/2026-W40"), member(ada), null).andExpect(status().isNotFound());

        due.run(Instant.parse("2026-10-05T06:00:00Z"));
        due.run(Instant.parse("2026-10-05T07:00:00Z")); // a second run creates nothing more

        var review = read(send(get(REVIEWS + "/2026-W40"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));
        assertThat(review.get("from").asText()).isEqualTo("2026-09-28T00:00:00Z");
        assertThat(review.get("to").asText()).isEqualTo("2026-10-05T00:00:00Z");
        assertThat(review.get("figures").get("tradeCount").asInt()).isEqualTo(2);
        assertThat(review.get("figures").get("totalR").asText()).isEqualTo("1.0000");
        assertThat(review.get("bestTrade").get("tradeId").asText()).isEqualTo(win.toString());
        assertThat(review.get("bestTrade").get("symbol").asText()).isEqualTo("XAUUSD");
        assertThat(review.get("bestTrade").get("direction").asText()).isEqualTo("LONG");
        assertThat(review.get("bestTrade").get("rMultiple").asText()).isEqualTo("2.0000");
        assertThat(review.get("bestTrade").get("gone").asBoolean()).isFalse();
        assertThat(review.get("worstTrade").get("tradeId").asText()).isEqualTo(loss.toString());
        assertThat(review.get("completedAt").isNull()).isTrue();
        var rows = outbox(ada);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get("event_version")).isEqualTo(1);
            var payload = (String) row.get("payload");
            assertThat(payload).contains("\"isoWeek\": \"2026-W40\"").contains(ada.toString());
            assertThat(payload).doesNotContain("figures").doesNotContain("netResult");
        });
        assertThat(jdbc.queryForObject(
                        "SELECT created_by FROM journal.weekly_reviews WHERE user_id = ?", String.class, ada))
                .isEqualTo("system");
    }

    @Test
    void job_memberInLosAngeles_waitsForTheirLocalMonday0600() throws Exception {
        profileIn(ada, "America/Los_Angeles");
        var book = book(ada);
        closed(ada, book, Instant.parse("2026-10-05T03:00:00Z"), "2010.00"); // Sunday 20:00 in Los Angeles: W40

        due.run(Instant.parse("2026-10-05T12:59:00Z")); // Monday 05:59 in Los Angeles (PDT)
        assertThat(outbox(ada)).isEmpty();

        due.run(Instant.parse("2026-10-05T13:00:00Z"));
        var review = read(send(get(REVIEWS + "/2026-W40"), member(ada), null).andExpect(status().isOk()));
        assertThat(review.get("from").asText()).isEqualTo("2026-09-28T07:00:00Z");
        assertThat(review.get("figures").get("tradeCount").asInt()).isEqualTo(1);
        assertThat(outbox(ada)).hasSize(1);
    }

    // --- create

    @Test
    void createWeeklyReview_endedWeek_201WithoutReminder_secondIs409() throws Exception {
        var book = book(ada);
        var trade = closed(ada, book, Instant.parse("2026-11-04T10:00:00Z"), "2005.00"); // 2026-W45, +0.5 R

        var review = create(ada, "2026-W45");

        assertThat(review.get("isoWeek").asText()).isEqualTo("2026-W45");
        assertThat(review.get("version").asLong()).isZero();
        assertThat(review.get("bestTrade").get("tradeId").asText()).isEqualTo(trade.toString());
        assertThat(review.get("figures").get("winRate").asText()).isEqualTo("1.0000");
        assertThat(outbox(ada)).isEmpty();
        send(post(REVIEWS), member(ada), mapper.createObjectNode().put("isoWeek", "2026-W45"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WEEKLY_REVIEW_EXISTS"));
    }

    @Test
    void createWeeklyReview_badOrUnendedWeek_400_unverified_403() throws Exception {
        send(post(REVIEWS), member(ada), mapper.createObjectNode().put("isoWeek", "2099-W01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REVIEWS), member(ada), mapper.createObjectNode().put("isoWeek", "2027-W53"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REVIEWS), member(ada), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REVIEWS), unverified(ada), mapper.createObjectNode().put("isoWeek", "2026-W45"))
                .andExpect(status().isForbidden());
        send(get(REVIEWS), null, null).andExpect(status().isUnauthorized());
    }

    // --- read

    @Test
    void getMyWeeklyReview_anotherMembers_isNotFound_alsoForAnAdministrator() throws Exception {
        create(ada, "2026-W44");

        send(get(REVIEWS + "/2026-W44"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WEEKLY_REVIEW_NOT_FOUND"));
        send(get(REVIEWS + "/2026-W44"), administrator(bob), null).andExpect(status().isNotFound());
        send(put(REVIEWS + "/2026-W44"), administrator(bob), edit("x", null, false, 0))
                .andExpect(status().isNotFound());
        send(post(REVIEWS + "/2026-W44/recompute"), member(bob), version(0)).andExpect(status().isNotFound());
        send(get(REVIEWS + "/2026-W43"), member(ada), null).andExpect(status().isNotFound());
        send(get(REVIEWS + "/2026-50"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(read(send(get(REVIEWS), member(bob), null).andExpect(status().isOk()))
                        .get("total")
                        .asLong())
                .isZero();
    }

    @Test
    void listMyWeeklyReviews_newestWeekFirst_withFigures_pageValidated() throws Exception {
        var book = book(ada);
        closed(ada, book, Instant.parse("2026-11-04T10:00:00Z"), "2010.00");
        create(ada, "2026-W43");
        create(ada, "2026-W45");

        var page = read(send(get(REVIEWS), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(page.get("total").asLong()).isEqualTo(2);
        var first = page.get("items").get(0);
        assertThat(first.get("isoWeek").asText()).isEqualTo("2026-W45");
        assertThat(first.get("tradeCount").asInt()).isEqualTo(1);
        assertThat(first.get("totalR").asText()).isEqualTo("1.0000");
        assertThat(first.get("completed").asBoolean()).isFalse();
        assertThat(page.get("items").get(1).get("isoWeek").asText()).isEqualTo("2026-W43");
        assertThat(page.get("items").get(1).get("totalR").isNull()).isTrue();
        send(get(REVIEWS).param("size", "101"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // --- update and recompute

    @Test
    void updateWeeklyReview_completeAndReopen_withValidationAndVersionConflict() throws Exception {
        create(ada, "2026-W42");

        var completed = read(send(put(REVIEWS + "/2026-W42"), member(ada), edit(" Calm ", "Wait", true, 0))
                .andExpect(status().isOk()));
        assertThat(completed.get("notes").asText()).isEqualTo("Calm");
        assertThat(completed.get("focusNextWeek").asText()).isEqualTo("Wait");
        assertThat(completed.get("completedAt").isNull()).isFalse();
        assertThat(completed.get("version").asLong()).isEqualTo(1);

        send(put(REVIEWS + "/2026-W42"), member(ada), edit("Calm", "Wait", false, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        send(put(REVIEWS + "/2026-W42"), member(ada), edit("x".repeat(4001), null, false, 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(REVIEWS + "/2026-W41"), member(ada), edit(null, null, false, 0))
                .andExpect(status().isNotFound());

        var reopened = read(send(put(REVIEWS + "/2026-W42"), member(ada), edit("Calm", "Wait", false, 1))
                .andExpect(status().isOk()));
        assertThat(reopened.get("completedAt").isNull()).isTrue();
        assertThat(reopened.get("version").asLong()).isEqualTo(2);
    }

    @Test
    void recomputeWeeklyReview_openTakesNewTrades_completedIs409_deletedBestTradeIsGone() throws Exception {
        var book = book(ada);
        closed(ada, book, Instant.parse("2026-10-28T10:00:00Z"), "2010.00"); // 2026-W44
        create(ada, "2026-W44");
        var better = closed(ada, book, Instant.parse("2026-10-29T10:00:00Z"), "2030.00"); // +3 R

        send(post(REVIEWS + "/2026-W44/recompute"), member(ada), version(5))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        var recomputed = read(send(post(REVIEWS + "/2026-W44/recompute"), member(ada), version(0))
                .andExpect(status().isOk()));
        assertThat(recomputed.get("figures").get("tradeCount").asInt()).isEqualTo(2);
        assertThat(recomputed.get("bestTrade").get("tradeId").asText()).isEqualTo(better.toString());
        assertThat(recomputed.get("version").asLong()).isEqualTo(1);

        send(delete(TRADES + "/" + better), member(ada), null).andExpect(status().isNoContent());
        var gone = read(send(get(REVIEWS + "/2026-W44"), member(ada), null).andExpect(status().isOk()));
        assertThat(gone.get("bestTrade").get("tradeId").asText()).isEqualTo(better.toString());
        assertThat(gone.get("bestTrade").get("gone").asBoolean()).isTrue();
        assertThat(gone.get("bestTrade").get("symbol").isNull()).isTrue();
        assertThat(gone.get("figures").get("tradeCount").asInt()).isEqualTo(2); // the snapshot is kept

        send(put(REVIEWS + "/2026-W44"), member(ada), edit(null, null, true, 1)).andExpect(status().isOk());
        send(post(REVIEWS + "/2026-W44/recompute"), member(ada), version(2))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WEEKLY_REVIEW_COMPLETED"));
        send(post(REVIEWS + "/2026-W44/recompute"), member(ada), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // --- export and deletion

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_reviews_areExportedThenErased() throws Exception {
        create(ada, "2026-W46");
        create(bob, "2026-W46");
        send(put(REVIEWS + "/2026-W46"), member(ada), edit("Exported", null, false, 0))
                .andExpect(status().isOk());

        var data = (Map<String, Object>) exporter.export(ada).data();
        assertThat((List<ExportedWeeklyReview>) data.get("weeklyReviews"))
                .singleElement()
                .satisfies(review -> {
                    assertThat(review.isoWeek()).isEqualTo("2026-W46");
                    assertThat(review.notes()).isEqualTo("Exported");
                    assertThat(review.figures().tradeCount()).isZero();
                });

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.weekly_reviews WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.weekly_reviews WHERE user_id = ?", Integer.class, bob))
                .isEqualTo(1);
    }
}
