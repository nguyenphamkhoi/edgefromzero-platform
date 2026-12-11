package com.edgefromzero.notification.newsletter;

import com.edgefromzero.notification.newsletter.application.ConfirmedSubscriber;
import com.edgefromzero.notification.newsletter.application.NewsletterSubscriberStore;
import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** An in-memory {@link NewsletterSubscriberStore} for unit tests, with the SQL store's rules. */
public class FakeNewsletterSubscriberStore implements NewsletterSubscriberStore {

    /** One row; mutable, as the table is. */
    public static final class Row {
        public UUID id;
        public String email;
        public UUID userId;
        public SubscriberStatus status;
        public String source;
        public Instant confirmedAt;
        public Instant unsubscribedAt;
        public String tokenHash;
        public Instant expiresAt;
        public Instant createdAt;
        public long version;
    }

    public final Map<String, Row> rows = new ConcurrentHashMap<>();

    public Row row(String email) {
        return rows.get(email);
    }

    @Override
    public Optional<StoredSubscriber> lockByEmail(String email) {
        return Optional.ofNullable(rows.get(email)).map(row -> new StoredSubscriber(row.id, row.status));
    }

    @Override
    public boolean insertPending(UUID id, String email, String tokenHash, Instant expiresAt, Instant now) {
        if (rows.containsKey(email)) {
            return false;
        }
        var row = new Row();
        row.id = id;
        row.email = email;
        row.status = SubscriberStatus.PENDING;
        row.source = "form";
        row.tokenHash = tokenHash;
        row.expiresAt = expiresAt;
        row.createdAt = now;
        rows.put(email, row);
        return true;
    }

    @Override
    public void renewPending(UUID id, String tokenHash, Instant expiresAt, Instant now) {
        rows.values().stream().filter(r -> r.id.equals(id)).forEach(r -> {
            r.status = SubscriberStatus.PENDING;
            r.tokenHash = tokenHash;
            r.expiresAt = expiresAt;
            r.version++;
        });
    }

    @Override
    public boolean confirm(String tokenHash, Instant now) {
        for (var row : rows.values()) {
            if (tokenHash.equals(row.tokenHash)
                    && row.expiresAt.isAfter(now)
                    && row.status == SubscriberStatus.PENDING) {
                row.status = SubscriberStatus.CONFIRMED;
                row.confirmedAt = now;
                row.tokenHash = null;
                row.expiresAt = null;
                row.version++;
                return true;
            }
        }
        return false;
    }

    @Override
    public void subscribeMember(UUID userId, String email, Instant now) {
        var row = rows.get(email);
        if (row == null) {
            row = new Row();
            row.id = UUID.randomUUID();
            row.email = email;
            row.source = "member";
            row.createdAt = now;
            rows.put(email, row);
        } else if (row.status == SubscriberStatus.CONFIRMED && userId.equals(row.userId)) {
            return;
        }
        if (row.status != SubscriberStatus.CONFIRMED) {
            row.confirmedAt = now;
        }
        row.userId = userId;
        row.status = SubscriberStatus.CONFIRMED;
        row.tokenHash = null;
        row.expiresAt = null;
        row.version++;
    }

    @Override
    public boolean unsubscribeById(UUID id, Instant now) {
        for (var row : rows.values()) {
            if (id.equals(row.id) && row.status != SubscriberStatus.UNSUBSCRIBED) {
                row.status = SubscriberStatus.UNSUBSCRIBED;
                row.unsubscribedAt = now;
                row.tokenHash = null;
                row.expiresAt = null;
                row.version++;
                return true;
            }
        }
        return false;
    }

    @Override
    public int unsubscribeMember(UUID userId, String email, Instant now) {
        var changed = 0;
        for (var row : rows.values()) {
            var mine = userId.equals(row.userId) || Objects.equals(email, row.email);
            if (mine && row.status != SubscriberStatus.UNSUBSCRIBED) {
                row.status = SubscriberStatus.UNSUBSCRIBED;
                row.unsubscribedAt = now;
                row.tokenHash = null;
                row.expiresAt = null;
                row.version++;
                changed++;
            }
        }
        return changed;
    }

    @Override
    public boolean isConfirmedFor(UUID userId, String email) {
        return rows.values().stream()
                .anyMatch(r -> (userId.equals(r.userId) || Objects.equals(email, r.email))
                        && r.status == SubscriberStatus.CONFIRMED);
    }

    @Override
    public List<ConfirmedSubscriber> confirmedAfter(UUID afterId, int limit) {
        return rows.values().stream()
                .filter(r -> r.status == SubscriberStatus.CONFIRMED)
                .filter(r -> afterId == null || r.id.compareTo(afterId) > 0)
                .sorted(Comparator.comparing((Row r) -> r.id))
                .limit(limit)
                .map(r -> new ConfirmedSubscriber(r.id, r.email))
                .toList();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var before = rows.size();
        rows.values().removeIf(r -> userId.equals(r.userId));
        return before - rows.size();
    }

    @Override
    public List<ExportedSubscription> allOf(UUID userId) {
        var list = new ArrayList<ExportedSubscription>();
        rows.values().stream()
                .filter(r -> userId.equals(r.userId))
                .sorted(Comparator.comparing((Row r) -> r.createdAt))
                .forEach(r -> list.add(new ExportedSubscription(
                        r.email, r.status, r.source, r.confirmedAt, r.unsubscribedAt, r.createdAt)));
        return list;
    }
}
