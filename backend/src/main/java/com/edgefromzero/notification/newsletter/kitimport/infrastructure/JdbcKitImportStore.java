package com.edgefromzero.notification.newsletter.kitimport.infrastructure;

import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import com.edgefromzero.notification.newsletter.kitimport.application.KitImportStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

/**
 * {@link KitImportStore} with plain SQL on the expression of the unique index {@code newsletter_subscribers_email_uq}
 * ({@code lower(email)}): reads with {@code = ANY (?)}, writes with one multi-row {@code INSERT … ON CONFLICT DO UPDATE …
 * WHERE status = 'PENDING' RETURNING} per batch. A returned row whose id is the one sent was inserted; any other
 * returned row was a {@code PENDING} row upgraded; a row not returned was left as it is.
 */
@Repository
class JdbcKitImportStore implements KitImportStore {

    private static final String TABLE = "notification.newsletter_subscribers";
    private static final String UPSERT_HEAD = "INSERT INTO " + TABLE
            + " AS s (id, email, status, source, confirmed_at, unsubscribed_at, created_at, updated_at, created_by,"
            + " updated_by) VALUES ";
    private static final String VALUES = "(?, ?, ?, 'kit', ?::timestamptz, ?::timestamptz, ?, ?, ?, ?)";
    private static final String UPSERT_TAIL = " ON CONFLICT ((lower(email))) DO UPDATE SET status = EXCLUDED.status,"
            + " confirmed_at = EXCLUDED.confirmed_at, unsubscribed_at = EXCLUDED.unsubscribed_at,"
            + " confirm_token_hash = NULL, confirm_expires_at = NULL, updated_at = EXCLUDED.updated_at,"
            + " updated_by = EXCLUDED.updated_by, version = s.version + 1 WHERE s.status = 'PENDING'"
            + " RETURNING s.id, s.status";

    private final JdbcTemplate jdbc;

    JdbcKitImportStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, SubscriberStatus> statusesOf(Collection<String> emails) {
        var found = new HashMap<String, SubscriberStatus>();
        for (var batch : batches(List.copyOf(emails))) {
            jdbc.query(
                    "SELECT lower(email) AS email, status FROM " + TABLE + " WHERE lower(email) = ANY (?)",
                    ps -> ps.setArray(1, ps.getConnection().createArrayOf("text", batch.toArray())),
                    rs -> {
                        found.put(rs.getString("email"), SubscriberStatus.valueOf(rs.getString("status")));
                    });
        }
        return found;
    }

    @Override
    public Written upsert(List<KitRow> rows, String actor, Instant now) {
        var confirmed = 0;
        var unsubscribed = 0;
        var upgraded = 0;
        var at = Timestamp.from(now);
        for (var batch : batches(rows)) {
            var sql = new StringBuilder(UPSERT_HEAD);
            var args = new ArrayList<Object>(batch.size() * 9);
            var newIds = new HashSet<UUID>();
            for (var row : batch) {
                if (!newIds.isEmpty()) {
                    sql.append(", ");
                }
                sql.append(VALUES);
                newIds.add(row.id());
                args.add(row.id());
                args.add(row.email());
                args.add(row.status().name());
                args.add(timestamp(row.confirmedAt()));
                args.add(timestamp(row.unsubscribedAt()));
                args.add(at);
                args.add(at);
                args.add(actor);
                args.add(actor);
            }
            sql.append(UPSERT_TAIL);
            var written = jdbc.query(
                    sql.toString(),
                    (rs, n) -> new WrittenRow(
                            rs.getObject("id", UUID.class), SubscriberStatus.valueOf(rs.getString("status"))),
                    args.toArray());
            for (var row : written) {
                if (!newIds.contains(row.id())) {
                    upgraded++;
                } else if (row.status() == SubscriberStatus.CONFIRMED) {
                    confirmed++;
                } else {
                    unsubscribed++;
                }
            }
        }
        return new Written(confirmed, unsubscribed, upgraded);
    }

    private record WrittenRow(UUID id, SubscriberStatus status) {}

    @Nullable
    private static Timestamp timestamp(@Nullable Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static <T> List<List<T>> batches(List<T> items) {
        var batches = new ArrayList<List<T>>();
        for (var from = 0; from < items.size(); from += BATCH) {
            batches.add(items.subList(from, Math.min(items.size(), from + BATCH)));
        }
        return batches;
    }
}
