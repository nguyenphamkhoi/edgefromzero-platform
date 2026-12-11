package com.edgefromzero.journal.review;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.edgefromzero.journal.review.application.ExportedTradeReview;
import com.edgefromzero.journal.review.application.ReviewedTrades;
import com.edgefromzero.journal.review.domain.PlanFollowed;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-08 against PostgreSQL: the Review's GET and PUT (success, validation, forbidden, another member's Trade → 404 also
 * for an Administrator, not found, the conflicts), the Mistakes written through JRN-09 in the Review's transaction, the
 * lesson Post read through the content facade (published, unknown, no longer published), "to review" on the Trade list,
 * the undo's count of reviewed Trades, two saves at once, the data export and the account deletion.
 */
class TradeReviewsIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    @Autowired
    private ReviewedTrades reviewedTrades;

    @Autowired
    private Clock clock;

    private record Book(UUID account, UUID instrument) {}

    private Book book(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Main " + UUID.randomUUID().toString().substring(0, 6))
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

    /** A Trade of {@code book}: closed at {@code closedAt} when given, else open. */
    private UUID trade(UUID owner, Book book, String closedAt) throws Exception {
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", closedAt == null ? "OPEN" : "CLOSED")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", "2026-12-01T08:00:00Z")
                .put("entryPrice", "2000.00")
                .put("size", "1")
                .put("initialSl", "1990.00");
        var exits = body.putArray("exits");
        body.putArray("tags");
        if (closedAt != null) {
            exits.addObject().put("exitedAt", closedAt).put("price", "2010").put("size", "1");
        }
        return id(read(send(post(TRADES), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID closedTrade(UUID owner) throws Exception {
        return trade(owner, book(owner), "2026-12-01T09:00:00Z");
    }

    private UUID mistake(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode().put("group", "EXECUTION").put("name", name + " " + suffix);
        return id(
                read(send(post("/api/v1/journal/mistakes"), member(owner), body).andExpect(status().isCreated())));
    }

    /** A content Post in {@code status}, written as the forum's tests do (the content module's own table). */
    private UUID blogPost(String title, String status) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var published = "PUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, 'article', '<p>Body</p>', 'Body', ?,"
                        + " NULL, ?, ?, ?)",
                id,
                now,
                now,
                "lesson-" + id.toString().substring(0, 8),
                title,
                "Why the stop-loss stays where the plan put it, every single time.",
                status,
                published ? now : null,
                published ? now : null,
                published);
        return id;
    }

    private static String review(UUID trade) {
        return TRADES + "/" + trade + "/review";
    }

    private ObjectNode body(String planFollowed, UUID lessonPostId, Object... idCostPairs) {
        var body = mapper.createObjectNode()
                .put("planFollowed", planFollowed)
                .put("emotionAfterIntensity", 3)
                .put("wentWell", "  Waited for the close  ")
                .put("lesson", "Leave the stop where the plan put it");
        body.putArray("emotionsAfter").add("CALM").add("FRUSTRATED");
        if (lessonPostId != null) {
            body.put("lessonPostId", lessonPostId.toString());
        }
        var mistakes = body.putArray("mistakes");
        for (var i = 0; i < idCostPairs.length; i += 2) {
            var item = mistakes.addObject().put("mistakeId", idCostPairs[i].toString());
            if (idCostPairs[i + 1] != null) {
                item.put("costR", idCostPairs[i + 1].toString());
            }
        }
        return body;
    }

    private ResultActions save(UUID trade, String token, ObjectNode body) throws Exception {
        return send(put(review(trade)), token, body);
    }

    // --- GET

    @Test
    void getTradeReview_withoutReview_isEmpty_alsoForAnOpenTrade() throws Exception {
        var open = trade(ada, book(ada), null);

        var view = read(send(get(review(open)), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(view.get("planFollowed").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(view.get("mistakes")).isEmpty();
        assertThat(view.get("emotionsAfter")).isEmpty();
        assertThat(view.get("lessonPost").isNull()).isTrue();
        assertThat(view.get("lessonPostUnavailable").asBoolean()).isFalse();
    }

    @Test
    void getTradeReview_anotherMembersTrade_isNotFound_alsoForAnAdministrator_andUnknownIsNotFound() throws Exception {
        var trade = closedTrade(ada);
        save(trade, member(ada), body("YES", null)).andExpect(status().isOk());

        send(get(review(trade)), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADE_NOT_FOUND"));
        send(get(review(trade)), administrator(bob), null).andExpect(status().isNotFound());
        send(get(review(UUID.randomUUID())), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADE_NOT_FOUND"));
        send(get(review(trade)), unverified(ada), null).andExpect(status().isForbidden());
        send(get(review(trade)), null, null).andExpect(status().isUnauthorized());
    }

    // --- PUT

    @Test
    void saveTradeReview_closedTrade_storesEveryField_withMistakesAndLessonPost_asGetReadsIt() throws Exception {
        var trade = closedTrade(ada);
        var moved = mistake(ada, "Moved stop-loss");
        var late = mistake(ada, "Late entry");
        var lesson = blogPost("Keep the stop", "PUBLISHED");

        var saved = read(save(trade, member(ada), body("PARTLY", lesson, moved, "0.5", late, null))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(saved.get("planFollowed").asText()).isEqualTo("PARTLY");
        assertThat(saved.get("emotionsAfter")).extracting(JsonNode::asText).containsExactly("CALM", "FRUSTRATED");
        assertThat(saved.get("emotionAfterIntensity").asInt()).isEqualTo(3);
        assertThat(saved.get("wentWell").asText()).isEqualTo("Waited for the close");
        assertThat(saved.get("lessonPost").get("id").asText()).isEqualTo(lesson.toString());
        assertThat(saved.get("lessonPost").get("title").asText()).isEqualTo("Keep the stop");
        assertThat(saved.get("lessonPost").get("slug").asText()).startsWith("lesson-");
        assertThat(saved.get("lessonPostUnavailable").asBoolean()).isFalse();
        assertThat(saved.get("mistakes")).hasSize(2);
        assertThat(saved.get("mistakes")).anySatisfy(m -> {
            assertThat(m.get("mistakeId").asText()).isEqualTo(moved.toString());
            assertThat(m.get("costR").asText()).isEqualTo("0.5");
            assertThat(m.get("group").asText()).isEqualTo("EXECUTION");
        });
        assertThat(Instant.parse(saved.get("reviewedAt").asText())).isNotNull();
        assertThat(read(send(get(review(trade)), member(ada), null).andExpect(status().isOk())))
                .isEqualTo(saved);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_mistakes WHERE user_id = ? AND trade_id = ?",
                        Integer.class,
                        ada,
                        trade))
                .isEqualTo(2);
    }

    @Test
    void saveTradeReview_again_replacesTheReviewAndItsMistakes_andKeepsTheFirstReviewTime() throws Exception {
        var trade = closedTrade(ada);
        var moved = mistake(ada, "Moved stop-loss");
        var first = read(save(trade, member(ada), body("YES", null, moved, "1")).andExpect(status().isOk()));
        Thread.sleep(5);

        var plain = mapper.createObjectNode().put("planFollowed", "NO");
        plain.putArray("mistakes");
        plain.putArray("emotionsAfter");
        var second = read(save(trade, member(ada), plain).andExpect(status().isOk()));

        assertThat(second.get("planFollowed").asText()).isEqualTo("NO");
        assertThat(second.get("wentWell").isNull()).isTrue();
        assertThat(second.get("emotionAfterIntensity").isNull()).isTrue();
        assertThat(second.get("mistakes")).isEmpty();
        assertThat(second.get("reviewedAt").asText())
                .isEqualTo(first.get("reviewedAt").asText());
        var row = jdbc.queryForMap(
                "SELECT reviewed_at, updated_at FROM journal.trade_reviews WHERE user_id = ? AND trade_id = ?",
                ada,
                trade);
        assertThat(((Timestamp) row.get("updated_at")).toInstant())
                .isAfter(((Timestamp) row.get("reviewed_at")).toInstant());
    }

    @Test
    void saveTradeReview_brokenFields_areValidationErrors() throws Exception {
        var trade = closedTrade(ada);
        var missing = body("YES", null);
        missing.remove("planFollowed");
        save(trade, member(ada), missing)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        save(trade, member(ada), body("MAYBE", null)).andExpect(status().isBadRequest());
        save(trade, member(ada), body("YES", null).put("lesson", "x".repeat(2001)))
                .andExpect(status().isBadRequest());
        save(trade, member(ada), body("YES", null).put("emotionAfterIntensity", 6))
                .andExpect(status().isBadRequest());
        var unknownEmotion = body("YES", null);
        unknownEmotion.putArray("emotionsAfter").add("HAPPY");
        save(trade, member(ada), unknownEmotion).andExpect(status().isBadRequest());
        save(trade, member(ada), body("YES", null, UUID.randomUUID(), "100.5")).andExpect(status().isBadRequest());
        var twice = UUID.randomUUID();
        save(trade, member(ada), body("YES", null, twice, null, twice, "1")).andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_reviews WHERE user_id = ?", Integer.class, ada))
                .isZero();
    }

    @Test
    void saveTradeReview_withoutJournalUse_isForbidden_anotherMembersTrade_isNotFound() throws Exception {
        var trade = closedTrade(ada);

        save(trade, unverified(ada), body("YES", null)).andExpect(status().isForbidden());
        save(trade, member(bob), body("YES", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADE_NOT_FOUND"));
        save(trade, administrator(bob), body("YES", null)).andExpect(status().isNotFound());
        save(UUID.randomUUID(), member(ada), body("YES", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADE_NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_reviews WHERE trade_id = ?", Integer.class, trade))
                .isZero();
    }

    @Test
    void saveTradeReview_openTrade_isNotClosed() throws Exception {
        var open = trade(ada, book(ada), null);

        save(open, member(ada), body("YES", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRADE_NOT_CLOSED"));
    }

    @Test
    void saveTradeReview_lessonPostNotPublished_orAnotherMembersMistake_isNotFound_andNothingChanges()
            throws Exception {
        var trade = closedTrade(ada);
        var kept = mistake(ada, "Kept");
        save(trade, member(ada), body("YES", null, kept, "1")).andExpect(status().isOk());
        var draft = blogPost("A draft", "DRAFT");
        var bobs = mistake(bob, "Bob's");

        save(trade, member(ada), body("NO", draft))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LESSON_POST_NOT_FOUND"));
        save(trade, member(ada), body("NO", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LESSON_POST_NOT_FOUND"));
        save(trade, member(ada), body("NO", null, bobs, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MISTAKE_NOT_FOUND"));

        var view = read(send(get(review(trade)), member(ada), null));
        assertThat(view.get("planFollowed").asText()).isEqualTo("YES");
        assertThat(view.get("mistakes"))
                .singleElement()
                .satisfies(m -> assertThat(m.get("mistakeId").asText()).isEqualTo(kept.toString()));
    }

    @Test
    void saveTradeReview_retiredMistakeAddedAnew_isRefused_andTheReviewIsNotStored() throws Exception {
        var trade = closedTrade(ada);
        var old = mistake(ada, "Old habit");
        send(
                        put("/api/v1/journal/mistakes/" + old),
                        member(ada),
                        mapper.createObjectNode()
                                .put("group", "EXECUTION")
                                .put("name", "Old habit " + suffix)
                                .put("retired", true))
                .andExpect(status().isOk());

        save(trade, member(ada), body("YES", null, old, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MISTAKE_RETIRED"));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_reviews WHERE trade_id = ?", Integer.class, trade))
                .isZero();
    }

    @Test
    void lessonPost_noLongerPublished_readsUnavailable_andStaysOnTheNextSave() throws Exception {
        var trade = closedTrade(ada);
        var lesson = blogPost("Soon gone", "PUBLISHED");
        save(trade, member(ada), body("YES", lesson)).andExpect(status().isOk());
        jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED' WHERE id = ?", lesson);

        var view = read(send(get(review(trade)), member(ada), null).andExpect(status().isOk()));
        var again = read(save(trade, member(ada), body("PARTLY", lesson)).andExpect(status().isOk()));

        assertThat(view.get("lessonPost").isNull()).isTrue();
        assertThat(view.get("lessonPostUnavailable").asBoolean()).isTrue();
        assertThat(view.get("lessonPostId").asText()).isEqualTo(lesson.toString());
        assertThat(again.get("lessonPostUnavailable").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT lesson_post_id FROM journal.trade_reviews WHERE trade_id = ?", UUID.class, trade))
                .isEqualTo(lesson);
    }

    @Test
    void saveTradeReview_twoSavesAtOnce_bothSucceed_oneRowWithOneReviewTime() throws Exception {
        var trade = closedTrade(ada);

        var codes = concurrently(List.<Callable<Integer>>of(
                () -> save(trade, member(ada), body("YES", null))
                        .andReturn()
                        .getResponse()
                        .getStatus(),
                () -> save(trade, member(ada), body("NO", null))
                        .andReturn()
                        .getResponse()
                        .getStatus()));

        assertThat(codes).containsOnly(200);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_reviews WHERE trade_id = ?", Integer.class, trade))
                .isEqualTo(1);
    }

    // --- "To review" (decision 22)

    @Test
    void listMyTrades_toReview_listsClosedTradesWithoutReview_oldestCloseFirst_andFlagsThem() throws Exception {
        var book = book(ada);
        var later = trade(ada, book, "2026-12-03T09:00:00Z");
        var earlier = trade(ada, book, "2026-12-02T09:00:00Z");
        var reviewed = trade(ada, book, "2026-12-01T09:00:00Z");
        var open = trade(ada, book, null);
        save(reviewed, member(ada), body("YES", null)).andExpect(status().isOk());
        trade(bob, book(bob), "2026-12-01T09:00:00Z");

        var page = read(
                send(get(TRADES).param("toReview", "true"), member(ada), null).andExpect(status().isOk()));
        var all = read(send(get(TRADES), member(ada), null).andExpect(status().isOk()));

        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("items"))
                .extracting(item -> item.get("id").asText())
                .containsExactly(earlier.toString(), later.toString());
        assertThat(page.get("items"))
                .allSatisfy(item -> assertThat(item.get("toReview").asBoolean()).isTrue());
        for (var item : all.get("items")) {
            var expected = item.get("id").asText().equals(earlier.toString())
                    || item.get("id").asText().equals(later.toString());
            assertThat(item.get("toReview").asBoolean())
                    .as(item.get("id").asText())
                    .isEqualTo(expected);
        }
        assertThat(all.get("total").asLong()).isEqualTo(4);
        assertThat(read(send(get(TRADES).param("toReview", "true").param("status", "OPEN"), member(ada), null))
                        .get("total")
                        .asLong())
                .isZero();
        assertThat(open).isNotNull();
    }

    @Test
    void reviewedTrades_namesTheOwnersReviewedTradesAmongTheIds() throws Exception {
        var book = book(ada);
        var reviewed = trade(ada, book, "2026-12-01T09:00:00Z");
        var plain = trade(ada, book, "2026-12-01T10:00:00Z");
        save(reviewed, member(ada), body("YES", null)).andExpect(status().isOk());

        assertThat(reviewedTrades.withNotes(ada, List.of(reviewed, plain))).containsExactly(reviewed);
        assertThat(reviewedTrades.withNotes(bob, List.of(reviewed, plain))).isEmpty();
        assertThat(reviewedTrades.withNotes(ada, List.of())).isEmpty();
    }

    // --- Data export and account deletion (decision 32)

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheOwnersReviews() throws Exception {
        var adas = closedTrade(ada);
        var lesson = blogPost("Exported lesson", "PUBLISHED");
        save(adas, member(ada), body("PARTLY", lesson)).andExpect(status().isOk());
        var bobs = closedTrade(bob);
        save(bobs, member(bob), body("YES", null)).andExpect(status().isOk());

        var data = (Map<String, Object>) exporter.export(ada).data();
        assertThat((List<ExportedTradeReview>) data.get("reviews"))
                .singleElement()
                .satisfies(review -> {
                    assertThat(review.tradeId()).isEqualTo(adas);
                    assertThat(review.planFollowed()).isEqualTo(PlanFollowed.PARTLY);
                    assertThat(review.lessonPostId()).isEqualTo(lesson);
                });

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        for (var table : List.of("trade_reviews", "trades")) {
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, ada))
                    .as(table)
                    .isZero();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, bob))
                    .as(table)
                    .isPositive();
        }
    }
}
