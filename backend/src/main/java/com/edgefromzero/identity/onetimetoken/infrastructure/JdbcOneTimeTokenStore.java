package com.edgefromzero.identity.onetimetoken.infrastructure;

import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOneTimeTokenStore implements OneTimeTokenStore {

    private final JdbcTemplate jdbc;

    JdbcOneTimeTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(OneTimeToken token) {
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, data, expires_at, used_at,"
                        + " created_at) VALUES (?, ?, ?, CAST(? AS JSONB), ?, ?, ?)",
                token.tokenHash(),
                token.purpose().name(),
                token.userId(),
                token.dataJson(),
                Timestamp.from(token.expiresAt()),
                token.usedAt() == null ? null : Timestamp.from(token.usedAt()),
                Timestamp.from(token.createdAt()));
    }

    @Override
    public Optional<UUID> findUsable(String tokenHash, TokenPurpose purpose, Instant now) {
        return jdbc
                .query(
                        "SELECT user_id FROM identity.one_time_tokens WHERE token_hash = ? AND purpose = ?"
                                + " AND used_at IS NULL AND expires_at > ?",
                        (rs, row) -> rs.getObject("user_id", UUID.class),
                        tokenHash,
                        purpose.name(),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> consume(String tokenHash, TokenPurpose purpose, Instant now) {
        return jdbc
                .query(
                        "UPDATE identity.one_time_tokens SET used_at = ? WHERE token_hash = ? AND purpose = ?"
                                + " AND used_at IS NULL AND expires_at > ? RETURNING user_id",
                        (rs, row) -> rs.getObject("user_id", UUID.class),
                        Timestamp.from(now),
                        tokenHash,
                        purpose.name(),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Consumed> consumeWithData(String tokenHash, TokenPurpose purpose, Instant now) {
        return jdbc
                .query(
                        "UPDATE identity.one_time_tokens SET used_at = ? WHERE token_hash = ? AND purpose = ?"
                                + " AND used_at IS NULL AND expires_at > ? RETURNING user_id, data::text AS data",
                        (rs, row) -> new Consumed(rs.getObject("user_id", UUID.class), rs.getString("data")),
                        Timestamp.from(now),
                        tokenHash,
                        purpose.name(),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public boolean hasUsable(UUID userId, TokenPurpose purpose, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.one_time_tokens WHERE user_id = ? AND purpose = ?"
                        + " AND used_at IS NULL AND expires_at > ?)",
                Boolean.class,
                userId,
                purpose.name(),
                Timestamp.from(now)));
    }

    @Override
    public void expireUnused(UUID userId, TokenPurpose purpose, Instant now) {
        jdbc.update(
                "UPDATE identity.one_time_tokens SET expires_at = ? WHERE user_id = ? AND purpose = ?"
                        + " AND used_at IS NULL AND expires_at > ?",
                Timestamp.from(now),
                userId,
                purpose.name(),
                Timestamp.from(now));
    }
}
