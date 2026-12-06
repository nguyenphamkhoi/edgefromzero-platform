package com.edgefromzero.common.event;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deletes what the events no longer need: {@code PUBLISHED} outbox rows after 7 days and inbox rows after 30 days.
 * Dead letters stay until an Administrator deals with them. Batches of 1 000 rows, each in its own transaction.
 */
@Component
public class EventCleanup {

    static final Duration OUTBOX_RETENTION = Duration.ofDays(7);
    static final Duration INBOX_RETENTION = Duration.ofDays(30);
    static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public EventCleanup(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, Clock clock) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Returns the number of rows deleted. */
    public int cleanup(String schema) {
        EventSchemas.require(schema);
        var now = clock.instant();
        return deleteInBatches(
                        "DELETE FROM " + schema + ".outbox_events WHERE ctid IN (SELECT ctid FROM " + schema
                                + ".outbox_events WHERE status = 'PUBLISHED' AND published_at < ? LIMIT " + BATCH_SIZE
                                + ")",
                        Timestamp.from(now.minus(OUTBOX_RETENTION)))
                + deleteInBatches(
                        "DELETE FROM " + schema + ".inbox_events WHERE ctid IN (SELECT ctid FROM " + schema
                                + ".inbox_events WHERE processed_at < ? LIMIT " + BATCH_SIZE + ")",
                        Timestamp.from(now.minus(INBOX_RETENTION)));
    }

    private int deleteInBatches(String sql, Timestamp before) {
        var total = 0;
        int deleted;
        do {
            var count = transactions.execute(status -> jdbc.update(sql, before));
            deleted = count == null ? 0 : count;
            total += deleted;
        } while (deleted == BATCH_SIZE);
        return total;
    }
}
