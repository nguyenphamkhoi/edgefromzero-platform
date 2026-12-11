package com.edgefromzero.identity.dataexport.infrastructure;

import com.edgefromzero.identity.dataexport.application.AccountData;
import com.edgefromzero.identity.dataexport.application.AccountDataReader;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** One read-only transaction, so the parts of the section agree with each other. */
@Repository
class JdbcAccountDataReader implements AccountDataReader {

    private record Found(AccountData.Account account, String avatarKey) {}

    private final JdbcTemplate jdbc;

    JdbcAccountDataReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Read> read(UUID userId) {
        var accounts = jdbc.query(
                "SELECT id, email, handle, display_name, status, email_verified_at, bio, website_url, time_zone,"
                        + " trust_level, created_at, last_login_at, deletion_due_at, avatar_key"
                        + " FROM identity.users WHERE id = ?",
                (rs, n) -> new Found(
                        new AccountData.Account(
                                rs.getObject("id", UUID.class),
                                rs.getString("email"),
                                rs.getString("handle"),
                                rs.getString("display_name"),
                                rs.getString("status"),
                                instant(rs, "email_verified_at"),
                                rs.getString("bio"),
                                rs.getString("website_url"),
                                rs.getString("time_zone"),
                                rs.getInt("trust_level"),
                                instant(rs, "created_at"),
                                instant(rs, "last_login_at"),
                                instant(rs, "deletion_due_at")),
                        rs.getString("avatar_key")),
                userId);
        if (accounts.isEmpty()) {
            return Optional.empty();
        }
        var account = accounts.get(0);
        var roles = jdbc.queryForList(
                "SELECT role FROM identity.user_roles WHERE user_id = ? ORDER BY role", String.class, userId);
        var passwordSet = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.credentials WHERE user_id = ?)", Boolean.class, userId));
        var totpEnabled = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.totp_factors WHERE user_id = ? AND confirmed_at IS NOT NULL)",
                Boolean.class,
                userId));
        var sanctions = jdbc.query(
                "SELECT kind, reason, created_at, until, lifted_at FROM identity.sanctions WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                (rs, n) -> new AccountData.Sanction(
                        rs.getString("kind"),
                        rs.getString("reason"),
                        instant(rs, "created_at"),
                        instant(rs, "until"),
                        instant(rs, "lifted_at")),
                userId);
        var sessions = jdbc.query(
                "SELECT id, created_at, last_used_at, revoked_at, ip, user_agent FROM identity.sessions"
                        + " WHERE user_id = ? ORDER BY created_at, id",
                (rs, n) -> new AccountData.Session(
                        rs.getObject("id", UUID.class),
                        instant(rs, "created_at"),
                        instant(rs, "last_used_at"),
                        instant(rs, "revoked_at"),
                        rs.getString("ip"),
                        rs.getString("user_agent")),
                userId);
        var oauthLinks = jdbc.query(
                "SELECT provider, email_at_link, created_at FROM identity.oauth_links WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                (rs, n) -> new AccountData.OauthLink(
                        rs.getString("provider"), rs.getString("email_at_link"), instant(rs, "created_at")),
                userId);
        var exports = jdbc.query(
                "SELECT id, status, created_at, ready_at, expires_at FROM identity.data_exports WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                (rs, n) -> new AccountData.ExportRequest(
                        rs.getObject("id", UUID.class),
                        rs.getString("status"),
                        instant(rs, "created_at"),
                        instant(rs, "ready_at"),
                        instant(rs, "expires_at")),
                userId);
        return Optional.of(new Read(
                new AccountData(
                        account.account(), roles, passwordSet, totpEnabled, sanctions, sessions, oauthLinks, exports),
                account.avatarKey()));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
