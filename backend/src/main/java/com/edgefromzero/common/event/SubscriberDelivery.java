package com.edgefromzero.common.event;

import com.edgefromzero.common.event.EventSubscriberRegistry.Subscription;
import java.sql.Timestamp;
import java.time.Clock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Calls one subscriber with one envelope, once in effect (ADR 0004). A transactional subscriber runs in its own
 * transaction together with the inbox insert {@code (event_id, subscriber)}: a conflict means the event was processed
 * and the call is skipped, a failure rolls both back. A subscriber with {@code transactional = false} (an SMTP send) is
 * called outside any transaction and its inbox row is written afterwards in a short one.
 */
@Component
public class SubscriberDelivery {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public SubscriberDelivery(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, Clock clock) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Throws whatever the subscriber throws; its writes and the inbox row are then rolled back. */
    public void deliver(Subscription subscription, EventEnvelope envelope) throws Exception {
        if (subscription.transactional()) {
            try {
                transactions.executeWithoutResult(status -> {
                    if (insertInbox(subscription, envelope) == 0) {
                        return; // already processed
                    }
                    try {
                        subscription.invoke(envelope);
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new CheckedFailure(e);
                    }
                });
            } catch (CheckedFailure e) {
                throw (Exception) e.getCause();
            }
        } else {
            if (processed(subscription, envelope)) {
                return;
            }
            subscription.invoke(envelope);
            transactions.executeWithoutResult(status -> insertInbox(subscription, envelope));
        }
    }

    private int insertInbox(Subscription subscription, EventEnvelope envelope) {
        return jdbc.update(
                "INSERT INTO " + EventSchemas.require(subscription.schema())
                        + ".inbox_events (event_id, subscriber, processed_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT (event_id, subscriber) DO NOTHING",
                envelope.eventId(),
                subscription.name(),
                Timestamp.from(clock.instant()));
    }

    private boolean processed(Subscription subscription, EventEnvelope envelope) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM " + EventSchemas.require(subscription.schema())
                        + ".inbox_events WHERE event_id = ? AND subscriber = ?",
                Integer.class,
                envelope.eventId(),
                subscription.name());
        return count != null && count > 0;
    }

    /** Carries a checked exception of the subscriber out of the transaction callback. */
    private static final class CheckedFailure extends RuntimeException {

        CheckedFailure(Exception cause) {
            super(cause);
        }
    }
}
