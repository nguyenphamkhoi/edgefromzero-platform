package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.image.application.TradeImageStore;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradeImageStore implements TradeImageStore {

    private static final String COLUMNS = "id, user_id, trade_id, stage, file_key, external_url, bytes, width, height,"
            + " caption, created_at, updated_at";
    /** By stage in the order of {@link ImageStage}, then by time added. */
    private static final String STAGE_ORDER = " ORDER BY CASE stage WHEN 'BEFORE_ENTRY' THEN 0 WHEN 'AT_ENTRY' THEN 1"
            + " WHEN 'AT_EXIT' THEN 2 ELSE 3 END, created_at, id";

    private final JdbcTemplate jdbc;

    JdbcTradeImageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean lockOwnedTrade(UUID userId, UUID tradeId) {
        // NO KEY UPDATE: serialises the image additions of one Trade without blocking the foreign-key checks of others
        return !jdbc.queryForList(
                        "SELECT id FROM journal.trades WHERE user_id = ? AND id = ? FOR NO KEY UPDATE",
                        UUID.class,
                        userId,
                        tradeId)
                .isEmpty();
    }

    @Override
    public boolean tradeExists(UUID userId, UUID tradeId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.trades WHERE user_id = ? AND id = ?)",
                Boolean.class,
                userId,
                tradeId));
    }

    @Override
    public int countOf(UUID userId, UUID tradeId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.trade_images WHERE user_id = ? AND trade_id = ?",
                Integer.class,
                userId,
                tradeId);
        return count == null ? 0 : count;
    }

    @Override
    public void insert(TradeImage image, String actor) {
        jdbc.update(
                "INSERT INTO journal.trade_images (id, created_at, updated_at, created_by, updated_by, user_id, trade_id,"
                        + " stage, file_key, external_url, bytes, width, height, caption)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                image.id(),
                Timestamp.from(image.createdAt()),
                Timestamp.from(image.updatedAt()),
                actor,
                actor,
                image.userId(),
                image.tradeId(),
                image.stage().name(),
                image.fileKey(),
                image.externalUrl(),
                image.bytes(),
                image.width(),
                image.height(),
                image.caption());
    }

    @Override
    public Optional<TradeImage> findOwned(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.trade_images WHERE user_id = ? AND id = ?",
                        (rs, row) -> image(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public List<TradeImage> listOf(UUID userId, UUID tradeId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trade_images WHERE user_id = ? AND trade_id = ?" + STAGE_ORDER,
                (rs, row) -> image(rs),
                userId,
                tradeId);
    }

    @Override
    public void update(TradeImage image, String actor) {
        jdbc.update(
                "UPDATE journal.trade_images SET stage = ?, caption = ?, updated_at = ?, updated_by = ?"
                        + " WHERE user_id = ? AND id = ?",
                image.stage().name(),
                image.caption(),
                Timestamp.from(image.updatedAt()),
                actor,
                image.userId(),
                image.id());
    }

    @Override
    public Optional<TradeImage> deleteOwned(UUID userId, UUID id) {
        return jdbc
                .query(
                        "DELETE FROM journal.trade_images WHERE user_id = ? AND id = ? RETURNING " + COLUMNS,
                        (rs, row) -> image(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public List<TradeImage> deleteOfTrades(UUID userId, Collection<UUID> tradeIds) {
        return jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "DELETE FROM journal.trade_images WHERE user_id = ? AND trade_id = ANY (?) RETURNING "
                                    + COLUMNS);
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("uuid", tradeIds.toArray()));
                    return statement;
                },
                (rs, row) -> image(rs));
    }

    @Override
    public Set<UUID> tradesWithImages(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT DISTINCT trade_id FROM journal.trade_images WHERE user_id = ? AND trade_id = ANY (?)");
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("uuid", tradeIds.toArray()));
                    return statement;
                },
                (rs, row) -> rs.getObject("trade_id", UUID.class)));
    }

    @Override
    public List<TradeImage> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trade_images WHERE user_id = ? ORDER BY created_at, id",
                (rs, row) -> image(rs),
                userId);
    }

    @Override
    public List<TradeImage> deleteAllOf(UUID userId) {
        return jdbc.query(
                "DELETE FROM journal.trade_images WHERE user_id = ? RETURNING " + COLUMNS,
                (rs, row) -> image(rs),
                userId);
    }

    private static TradeImage image(ResultSet rs) throws SQLException {
        return new TradeImage(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("trade_id", UUID.class),
                ImageStage.valueOf(rs.getString("stage")),
                rs.getString("file_key"),
                rs.getString("external_url"),
                rs.getLong("bytes"),
                rs.getObject("width", Integer.class),
                rs.getObject("height", Integer.class),
                rs.getString("caption"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
