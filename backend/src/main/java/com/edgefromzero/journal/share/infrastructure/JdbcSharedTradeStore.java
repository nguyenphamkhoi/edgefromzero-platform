package com.edgefromzero.journal.share.infrastructure;

import com.edgefromzero.journal.share.application.SharedTradeStore;
import com.edgefromzero.journal.share.domain.ShareStatus;
import com.edgefromzero.journal.share.domain.SharedTrade;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link SharedTradeStore} over {@code journal.shared_trades}; the projection is one JSONB object. */
@Repository
class JdbcSharedTradeStore implements SharedTradeStore {

    static final String SHARED_CONSTRAINT = "shared_trades_trade_shared_uq";

    private static final String COLUMNS = "id, user_id, trade_id, projection::text AS projection, status, shared_at,"
            + " unshared_at FROM journal.shared_trades";

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcSharedTradeStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId) {
        return jdbc
                .query(
                        "SELECT status FROM journal.trades WHERE id = ? AND user_id = ? FOR UPDATE",
                        (rs, row) -> TradeStatus.valueOf(rs.getString("status")),
                        tradeId,
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean sharedExists(UUID tradeId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.shared_trades WHERE trade_id = ? AND status = 'SHARED')",
                Boolean.class,
                tradeId));
    }

    @Override
    public void insert(SharedTrade share) {
        jdbc.update(
                "INSERT INTO journal.shared_trades (id, user_id, trade_id, projection, status, shared_at, unshared_at)"
                        + " VALUES (?, ?, ?, ?::jsonb, ?, ?, ?)",
                share.id(),
                share.userId(),
                share.tradeId(),
                json(share.projection()),
                share.status().name(),
                Timestamp.from(share.sharedAt()),
                timestamp(share.unsharedAt()));
    }

    @Override
    public Optional<SharedTrade> find(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " WHERE id = ?", (rs, row) -> share(rs), id).stream()
                .findFirst();
    }

    @Override
    public Optional<SharedTrade> lockOwned(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " WHERE id = ? AND user_id = ? FOR UPDATE",
                        (rs, row) -> share(rs),
                        id,
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public List<SharedTrade> lockSharedOfTrades(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return List.of();
        }
        var args = new ArrayList<Object>();
        args.add(userId);
        args.addAll(tradeIds);
        return jdbc.query(
                "SELECT " + COLUMNS + " WHERE user_id = ? AND status = 'SHARED' AND trade_id IN ("
                        + String.join(", ", Collections.nCopies(tradeIds.size(), "?")) + ") ORDER BY id FOR UPDATE",
                (rs, row) -> share(rs),
                args.toArray());
    }

    @Override
    public List<SharedTrade> lockSharedOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " WHERE user_id = ? AND status = 'SHARED' ORDER BY id FOR UPDATE",
                (rs, row) -> share(rs),
                userId);
    }

    @Override
    public void markUnshared(SharedTrade share) {
        jdbc.update(
                "UPDATE journal.shared_trades SET status = ?, unshared_at = ? WHERE id = ? AND user_id = ?",
                share.status().name(),
                timestamp(share.unsharedAt()),
                share.id(),
                share.userId());
    }

    @Override
    public List<SharedTrade> pageOf(UUID userId, int page, int size) {
        return jdbc.query(
                "SELECT " + COLUMNS + " WHERE user_id = ? ORDER BY shared_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, row) -> share(rs),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId) {
        var count =
                jdbc.queryForObject("SELECT count(*) FROM journal.shared_trades WHERE user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public List<SharedTrade> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " WHERE user_id = ? ORDER BY shared_at DESC, id DESC",
                (rs, row) -> share(rs),
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.shared_trades WHERE user_id = ?", userId);
    }

    private SharedTrade share(ResultSet rs) throws SQLException {
        return new SharedTrade(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("trade_id", UUID.class),
                projection(rs.getString("projection")),
                ShareStatus.valueOf(rs.getString("status")),
                instant(rs, "shared_at"),
                instant(rs, "unshared_at"));
    }

    private String json(SharedTrade.Projection projection) {
        var value = new LinkedHashMap<String, Object>();
        value.put("title", projection.title());
        value.put("bodyHtml", projection.bodyHtml());
        value.put("imageKeys", projection.imageKeys());
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write a Shared trade's projection", e);
        }
    }

    private SharedTrade.Projection projection(String json) {
        try {
            var node = objectMapper.readTree(json);
            var keys = new ArrayList<String>();
            node.path("imageKeys").forEach(key -> keys.add(key.asText()));
            return new SharedTrade.Projection(
                    node.path("title").asText(), node.path("bodyHtml").asText(), keys);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A Shared trade's projection is not valid JSON", e);
        }
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
