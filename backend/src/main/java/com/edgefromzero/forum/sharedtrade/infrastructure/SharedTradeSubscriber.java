package com.edgefromzero.forum.sharedtrade.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.forum.sharedtrade.application.SharedTradePosts;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code forum.shared-trade} (JRN-15, ARCHITECTURE 6.4): the journal's share events drive the Threads of "Trade
 * reviews". Transactional with its inbox row, so a second delivery of one event has no effect; the payload's
 * {@code shareId} is all it reads (v1 of each event).
 */
@Component
public class SharedTradeSubscriber {

    public static final String NAME = "forum.shared-trade";
    static final String SHARED = "journal.trade.shared";
    static final String UNSHARED = "journal.trade.unshared";

    private final SharedTradePosts posts;

    SharedTradeSubscriber(SharedTradePosts posts) {
        this.posts = posts;
    }

    @EventSubscriber(
            name = NAME,
            patterns = {SHARED, UNSHARED},
            schema = "forum")
    public void onShareEvent(EventEnvelope event) {
        var value = event.payload().path("shareId").asText(null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no shareId");
        }
        var shareId = UUID.fromString(value);
        switch (event.type()) {
            case SHARED -> posts.tradeShared(shareId);
            case UNSHARED -> posts.tradeUnshared(shareId);
            default ->
                throw new IllegalArgumentException(
                        "Event " + event.eventId() + " has the unexpected type " + event.type());
        }
    }
}
