package com.edgefromzero.notification.newsletter.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.notification.newsletter.application.ConfirmedSubscriber;
import com.edgefromzero.notification.newsletter.application.NewsletterSubscriberStore;
import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

/**
 * {@link NewsletterSubscriberStore} with plain SQL. The address is looked up by {@code lower(email)}, the expression of
 * the unique index {@code newsletter_subscribers_email_uq}; form rows are written by {@code system}, a Member's by the
 * Member's id.
 */
@Repository
class JdbcNewsletterSubscriberStore implements NewsletterSubscriberStore {

    private static final String TABLE = "notification.newsletter_subscribers";
    private static final String SYSTEM = "system";
    private static final UUID FIRST = new UUID(0, 0);

    private final JdbcTemplate jdbc;

    JdbcNewsletterSubscriberStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<StoredSubscriber> lockByEmail(String email) {
        return jdbc
                .query(
                        "SELECT id, status FROM " + TABLE + " WHERE lower(email) = ? FOR UPDATE",
                        (rs, n) -> new StoredSubscriber(
                                rs.getObject("id", UUID.class), SubscriberStatus.valueOf(rs.getString("status"))),
                        email)
                .stream()
                .findFirst();
    }

    @Override
    public boolean insertPending(UUID id, String email, String tokenHash, Instant expiresAt, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "INSERT INTO " + TABLE + " (id, email, status, source, confirm_token_hash, confirm_expires_at,"
                                + " created_at, updated_at, created_by, updated_by) VALUES (?, ?, 'PENDING', 'form', ?,"
                                + " ?, ?, ?, ?, ?) ON CONFLICT ((lower(email))) DO NOTHING",
                        id,
                        email,
                        tokenHash,
                        Timestamp.from(expiresAt),
                        at,
                        at,
                        SYSTEM,
                        SYSTEM)
                == 1;
    }

    @Override
    public void renewPending(UUID id, String tokenHash, Instant expiresAt, Instant now) {
        jdbc.update(
                "UPDATE " + TABLE + " SET status = 'PENDING', confirm_token_hash = ?, confirm_expires_at = ?,"
                        + " updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                tokenHash,
                Timestamp.from(expiresAt),
                Timestamp.from(now),
                SYSTEM,
                id);
    }

    @Override
    public boolean confirm(String tokenHash, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "UPDATE " + TABLE + " SET status = 'CONFIRMED', confirmed_at = ?, confirm_token_hash = NULL,"
                                + " confirm_expires_at = NULL, updated_at = ?, updated_by = ?, version = version + 1"
                                + " WHERE confirm_token_hash = ? AND confirm_expires_at > ? AND status = 'PENDING'",
                        at,
                        at,
                        SYSTEM,
                        tokenHash,
                        at)
                == 1;
    }

    @Override
    public void subscribeMember(UUID userId, String email, Instant now) {
        var at = Timestamp.from(now);
        var by = userId.toString();
        jdbc.update(
                "INSERT INTO " + TABLE + " AS s (id, email, user_id, status, source, confirmed_at, created_at,"
                        + " updated_at, created_by, updated_by) VALUES (?, ?, ?, 'CONFIRMED', 'member', ?, ?, ?, ?, ?)"
                        + " ON CONFLICT ((lower(email))) DO UPDATE SET user_id = EXCLUDED.user_id,"
                        + " status = 'CONFIRMED',"
                        + " confirmed_at = CASE WHEN s.status = 'CONFIRMED' THEN s.confirmed_at"
                        + " ELSE EXCLUDED.confirmed_at END,"
                        + " confirm_token_hash = NULL, confirm_expires_at = NULL, updated_at = EXCLUDED.updated_at,"
                        + " updated_by = EXCLUDED.updated_by, version = s.version + 1"
                        + " WHERE s.status <> 'CONFIRMED' OR s.user_id IS DISTINCT FROM EXCLUDED.user_id",
                Ids.newId(),
                email,
                userId,
                at,
                at,
                at,
                by,
                by);
    }

    @Override
    public int unsubscribeMember(UUID userId, @Nullable String email, Instant now) {
        var at = Timestamp.from(now);
        var set = "UPDATE " + TABLE + " SET status = 'UNSUBSCRIBED', unsubscribed_at = ?, confirm_token_hash = NULL,"
                + " confirm_expires_at = NULL, updated_at = ?, updated_by = ?, version = version + 1"
                + " WHERE status <> 'UNSUBSCRIBED' AND ";
        if (email == null) {
            return jdbc.update(set + "user_id = ?", at, at, userId.toString(), userId);
        }
        return jdbc.update(set + "(user_id = ? OR lower(email) = ?)", at, at, userId.toString(), userId, email);
    }

    @Override
    public boolean unsubscribeById(UUID id, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "UPDATE " + TABLE
                                + " SET status = 'UNSUBSCRIBED', unsubscribed_at = ?, confirm_token_hash = NULL,"
                                + " confirm_expires_at = NULL, updated_at = ?, updated_by = 'unsubscribe',"
                                + " version = version + 1 WHERE id = ? AND status <> 'UNSUBSCRIBED'",
                        at,
                        at,
                        id)
                == 1;
    }

    @Override
    public boolean isConfirmedFor(UUID userId, @Nullable String email) {
        var where = email == null ? "user_id = ?" : "(user_id = ? OR lower(email) = ?)";
        var args = email == null ? new Object[] {userId} : new Object[] {userId, email};
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM " + TABLE + " WHERE " + where + " AND status = 'CONFIRMED')",
                Boolean.class,
                args));
    }

    @Override
    public List<ConfirmedSubscriber> confirmedAfter(@Nullable UUID afterId, int limit) {
        return jdbc.query(
                "SELECT id, email FROM " + TABLE + " WHERE status = 'CONFIRMED' AND id > ? ORDER BY id LIMIT ?",
                (rs, n) -> new ConfirmedSubscriber(rs.getObject("id", UUID.class), rs.getString("email")),
                afterId == null ? FIRST : afterId,
                limit);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM " + TABLE + " WHERE user_id = ?", userId);
    }

    @Override
    public List<ExportedSubscription> allOf(UUID userId) {
        return jdbc.query(
                "SELECT email, status, source, confirmed_at, unsubscribed_at, created_at FROM " + TABLE
                        + " WHERE user_id = ? ORDER BY created_at, id",
                (rs, n) -> new ExportedSubscription(
                        rs.getString("email"),
                        SubscriberStatus.valueOf(rs.getString("status")),
                        rs.getString("source"),
                        instant(rs, "confirmed_at"),
                        instant(rs, "unsubscribed_at"),
                        rs.getTimestamp("created_at").toInstant()),
                userId);
    }

    @Nullable
    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
