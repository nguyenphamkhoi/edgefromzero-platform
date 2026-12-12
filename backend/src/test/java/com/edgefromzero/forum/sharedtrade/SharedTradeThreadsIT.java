package com.edgefromzero.forum.sharedtrade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.SharedTradeThreads;
import com.edgefromzero.forum.sharedtrade.infrastructure.SharedTradeSubscriber;
import com.edgefromzero.journal.JournalIntegrationTest;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * JRN-15 slice B against PostgreSQL: {@code forum.shared-trade} creates one Thread in "Trade reviews" with the owner as
 * author and the journal's stored HTML as its first post (twice delivered, one Thread), makes the owner Watching, skips a
 * share that is no longer SHARED, hides the Thread on unshare (actor {@code system}), and the facade
 * {@code SharedTradeThreads} answers visible Threads only. The Shared trades are made through the journal's endpoints.
 */
class SharedTradeThreadsIT extends JournalIntegrationTest {

    private static final UUID TRADE_REVIEWS = UUID.fromString("0193b5a0-0000-7000-8000-000000000002");

    @Autowired
    private InProcessEvents events;

    @Autowired
    private SharedTradeThreads sharedTradeThreads;

    // --- fixtures

    private UUID closedTrade(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Main " + UUID.randomUUID().toString().substring(0, 6))
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        var instruments = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        UUID instrument = null;
        for (var item : instruments.get("items")) {
            if (item.get("symbol").asText().equals("EURUSD")) {
                instrument = id(item);
            }
        }
        var body = mapper.createObjectNode()
                .put("accountId", accountId.toString())
                .put("instrumentId", String.valueOf(instrument))
                .put("direction", "SHORT")
                .put("status", "CLOSED")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", "2026-12-01T08:00:00Z")
                .put("entryPrice", "1.10000")
                .put("size", "1")
                .put("initialSl", "1.10100");
        body.putArray("exits")
                .addObject()
                .put("exitedAt", "2026-12-01T09:00:00Z")
                .put("price", "1.09800")
                .put("size", "1");
        body.putArray("tags");
        return id(read(send(post("/api/v1/journal/trades"), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID share(UUID owner) throws Exception {
        var body = mapper.createObjectNode();
        body.putArray("fields");
        body.putArray("imageIds");
        return id(read(send(post("/api/v1/journal/trades/" + closedTrade(owner) + "/shares"), member(owner), body)
                .andExpect(status().isCreated())));
    }

    private void deliver(String type, UUID shareId, UUID owner) {
        var payload =
                mapper.createObjectNode().put("shareId", shareId.toString()).put("userId", owner.toString());
        var event = new EventEnvelope(UUID.randomUUID(), type, 1, Instant.now(), "journal", payload);
        events.deliverTo(SharedTradeSubscriber.NAME, event);
        events.deliverTo(SharedTradeSubscriber.NAME, event);
    }

    private Map<String, Object> thread(UUID shareId) {
        return jdbc.queryForMap(
                "SELECT t.id, t.number, t.slug, t.category_id, t.author_id, t.title, t.first_body_html, t.status"
                        + " FROM forum.shared_trade_threads s JOIN forum.threads t ON t.id = s.thread_id"
                        + " WHERE s.share_id = ?",
                shareId);
    }

    private int threadsOfShare(UUID shareId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM forum.shared_trade_threads WHERE share_id = ?", Integer.class, shareId);
    }

    private String storedBody(UUID shareId) {
        return jdbc.queryForObject(
                "SELECT projection ->> 'bodyHtml' FROM journal.shared_trades WHERE id = ?", String.class, shareId);
    }

    // --- journal.trade.shared

    @Test
    void tradeShared_createsOneThreadInTradeReviews_asTheOwner_withTheStoredHtml() throws Exception {
        var shareId = share(ada);

        deliver("journal.trade.shared", shareId, ada);

        assertThat(threadsOfShare(shareId)).isEqualTo(1);
        var thread = thread(shareId);
        assertThat(thread.get("category_id")).isEqualTo(TRADE_REVIEWS);
        assertThat(thread.get("author_id")).isEqualTo(ada);
        assertThat(thread.get("title")).isEqualTo("EURUSD short · +2.00R");
        assertThat(thread.get("first_body_html")).isEqualTo(storedBody(shareId));
        assertThat(thread.get("status")).isEqualTo("VISIBLE");
        assertThat(jdbc.queryForObject(
                        "SELECT level FROM forum.subscriptions WHERE user_id = ? AND target_type = 'THREAD'"
                                + " AND target_id = ?",
                        String.class,
                        ada,
                        thread.get("id")))
                .isEqualTo("WATCHING");
        var number = ((Number) thread.get("number")).longValue();
        send(get("/api/v1/public/forum/threads/" + number), null, null).andExpect(status().isOk());

        var refs = sharedTradeThreads.threadsOf(Set.of(shareId, UUID.randomUUID()));
        assertThat(refs).containsOnlyKeys(shareId);
        assertThat(refs.get(shareId).number()).isEqualTo(number);
        assertThat(refs.get(shareId).slug()).isEqualTo(thread.get("slug"));
        var page = read(send(get("/api/v1/journal/shares"), member(ada), null).andExpect(status().isOk()));
        assertThat(page.at("/items/0/thread/number").asLong()).isEqualTo(number);
    }

    @Test
    void tradeShared_shareNoLongerShared_orUnknown_createsNothing() throws Exception {
        var shareId = share(ada);
        send(post("/api/v1/journal/shares/" + shareId + "/unshare"), member(ada), null)
                .andExpect(status().isOk());

        deliver("journal.trade.shared", shareId, ada);
        deliver("journal.trade.shared", UUID.randomUUID(), ada);

        assertThat(threadsOfShare(shareId)).isZero();
    }

    // --- journal.trade.unshared

    @Test
    void tradeUnshared_hidesTheThread_asSystem_andTheFacadeNoLongerAnswersIt() throws Exception {
        var shareId = share(ada);
        deliver("journal.trade.shared", shareId, ada);
        var thread = thread(shareId);
        var number = ((Number) thread.get("number")).longValue();
        send(post("/api/v1/journal/shares/" + shareId + "/unshare"), member(ada), null)
                .andExpect(status().isOk());

        deliver("journal.trade.unshared", shareId, ada);

        assertThat(thread(shareId).get("status")).isEqualTo("HIDDEN");
        send(get("/api/v1/public/forum/threads/" + number), null, null).andExpect(status().isNotFound());
        assertThat(sharedTradeThreads.threadsOf(Set.of(shareId))).isEmpty();
        var audit = jdbc.queryForList(
                "SELECT payload ->> 'actorLabel' AS actor, payload ->> 'after' AS after FROM forum.outbox_events"
                        + " WHERE event_type = 'forum.audit.recorded' AND payload ->> 'targetId' = ?"
                        + " AND payload ->> 'action' = 'thread.hidden'",
                thread.get("id").toString());
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.get("actor")).isEqualTo("system");
            assertThat((String) entry.get("after")).contains("Unshared by the author");
        });
        var page = read(send(get("/api/v1/journal/shares"), member(ada), null).andExpect(status().isOk()));
        assertThat(page.at("/items/0/thread").isNull()).isTrue();
    }

    @Test
    void tradeUnshared_withoutThread_changesNothing_andAMissingShareIdIsAnError() throws Exception {
        var shareId = share(ada);

        deliver("journal.trade.unshared", shareId, ada);

        assertThat(threadsOfShare(shareId)).isZero();
        var broken = new EventEnvelope(
                UUID.randomUUID(), "journal.trade.shared", 1, Instant.now(), "journal", mapper.createObjectNode());
        assertThatThrownBy(() -> events.deliverTo(SharedTradeSubscriber.NAME, broken))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void threadsOf_emptyOrTooMany_isEmptyOrRefused() {
        assertThat(sharedTradeThreads.threadsOf(Set.of())).isEmpty();
        var many = new HashSet<UUID>();
        for (var i = 0; i <= SharedTradeThreads.MAX_IDS; i++) {
            many.add(UUID.randomUUID());
        }
        assertThatThrownBy(() -> sharedTradeThreads.threadsOf(many)).isInstanceOf(IllegalArgumentException.class);
    }
}
