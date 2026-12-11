package com.edgefromzero.identity.oauth.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.oauth.application.OAuthConflictException;
import com.edgefromzero.identity.oauth.application.OAuthStore;
import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOAuthStore implements OAuthStore {

    private static final RowMapper<AccountRef> ACCOUNT = JdbcOAuthStore::account;

    private final JdbcTemplate jdbc;

    JdbcOAuthStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static AccountRef account(ResultSet rs, int row) throws SQLException {
        return new AccountRef(
                rs.getObject("id", UUID.class), rs.getString("handle"), AccountStatus.valueOf(rs.getString("status")));
    }

    @Override
    public Optional<AccountRef> findLinkedAccount(OAuthProvider provider, String subject) {
        return jdbc
                .query(
                        "SELECT u.id, COALESCE(u.handle, u.id::text) AS handle, u.status FROM identity.oauth_links l"
                                + " JOIN identity.users u ON u.id = l.user_id WHERE l.provider = ? AND l.subject = ?",
                        ACCOUNT,
                        provider.id(),
                        subject)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AccountRef> findLiveByEmail(EmailAddress email) {
        return jdbc
                .query(
                        "SELECT id, handle, status FROM identity.users WHERE email = ? AND status <> 'DELETED'",
                        ACCOUNT,
                        email.value())
                .stream()
                .findFirst();
    }

    @Override
    public boolean handleTaken(String handle) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.users WHERE handle = ? AND status <> 'DELETED')",
                Boolean.class,
                handle));
    }

    @Override
    public void insertLink(UUID userId, OAuthProvider provider, String subject, String emailAtLink, Instant now) {
        var at = Timestamp.from(now);
        try {
            jdbc.update(
                    "INSERT INTO identity.oauth_links (id, created_at, updated_at, created_by, updated_by, user_id,"
                            + " provider, subject, email_at_link) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Ids.newId(),
                    at,
                    at,
                    userId.toString(),
                    userId.toString(),
                    userId,
                    provider.id(),
                    subject,
                    emailAtLink);
        } catch (DuplicateKeyException duplicate) {
            throw new OAuthConflictException(duplicate);
        }
    }

    @Override
    public List<Link> findLinks(UUID userId) {
        return jdbc.query(
                "SELECT provider, created_at FROM identity.oauth_links WHERE user_id = ? ORDER BY created_at, provider",
                (rs, row) -> new Link(
                        OAuthProvider.fromId(rs.getString("provider")).orElseThrow(),
                        rs.getTimestamp("created_at").toInstant()),
                userId);
    }

    @Override
    public boolean hasPassword(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.credentials WHERE user_id = ?)", Boolean.class, userId));
    }

    @Override
    public boolean deleteLink(UUID userId, OAuthProvider provider) {
        return jdbc.update("DELETE FROM identity.oauth_links WHERE user_id = ? AND provider = ?", userId, provider.id())
                > 0;
    }

    @Override
    public void dropUnprovenClaim(UUID userId, Instant now) {
        jdbc.update("DELETE FROM identity.credentials WHERE user_id = ?", userId);
        jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL",
                Timestamp.from(now),
                userId);
    }

    @Override
    public Optional<String> handleOf(UUID userId) {
        return jdbc
                .queryForList(
                        "SELECT handle FROM identity.users WHERE id = ? AND handle IS NOT NULL", String.class, userId)
                .stream()
                .findFirst();
    }
}
