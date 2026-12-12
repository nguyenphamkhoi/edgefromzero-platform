package com.edgefromzero.journal.weeklyreview.infrastructure;

import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.trade.infrastructure.TradeFilterSql;
import com.edgefromzero.journal.weeklyreview.application.ExportedWeeklyReview;
import com.edgefromzero.journal.weeklyreview.application.TradeLink;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewStore;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewSummary;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.ReviewNotes;
import com.edgefromzero.journal.weeklyreview.domain.WeekFigures;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code journal.weekly_reviews} over JDBC. The snapshot's figures and top Mistakes are JSONB documents written and read
 * with the application's {@link ObjectMapper}; the Trades of a week are read with JRN-02's {@link TradeFilterSql}, so
 * "entered in the week" means what the analytics filter means (decision 11).
 */
@Repository
class JdbcWeeklyReviewStore implements WeeklyReviewStore {

    private static final String COLUMNS = "id, user_id, iso_week, week_start, week_end, figures::text AS figures,"
            + " top_mistakes::text AS top_mistakes, best_trade_id, worst_trade_id, notes, focus_next_week,"
            + " completed_at, created_at, updated_at, version";
    private static final TypeReference<List<WeekSnapshot.TopMistake>> TOP_MISTAKES = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcWeeklyReviewStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<WeeklyReview> findOwned(UUID userId, IsoWeek week) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.weekly_reviews WHERE user_id = ? AND iso_week = ?",
                        (rs, row) -> review(rs),
                        userId,
                        week.toString())
                .stream()
                .findFirst();
    }

    @Override
    public boolean exists(UUID userId, IsoWeek week) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.weekly_reviews WHERE user_id = ? AND iso_week = ?)",
                Boolean.class,
                userId,
                week.toString()));
    }

    @Override
    public List<WeeklyReviewSummary> pageOf(UUID userId, int page, int size) {
        return jdbc.query(
                "SELECT iso_week, (figures ->> 'tradeCount')::int AS trade_count, figures ->> 'totalR' AS total_r,"
                        + " completed_at, created_at FROM journal.weekly_reviews WHERE user_id = ?"
                        + " ORDER BY iso_week DESC LIMIT ? OFFSET ?",
                (rs, row) -> new WeeklyReviewSummary(
                        rs.getString("iso_week"),
                        rs.getInt("trade_count"),
                        rs.getString("total_r"),
                        rs.getTimestamp("completed_at") != null,
                        rs.getTimestamp("created_at").toInstant()),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.weekly_reviews WHERE user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public boolean insert(WeeklyReview review, String actor) {
        var snapshot = review.snapshot();
        return jdbc.update(
                        "INSERT INTO journal.weekly_reviews (id, created_at, updated_at, created_by, updated_by,"
                                + " version, user_id, iso_week, week_start, week_end, figures, top_mistakes,"
                                + " best_trade_id, worst_trade_id, notes, focus_next_week, completed_at)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?)"
                                + " ON CONFLICT (user_id, iso_week) DO NOTHING",
                        review.id(),
                        Timestamp.from(review.createdAt()),
                        Timestamp.from(review.updatedAt()),
                        actor,
                        actor,
                        review.version(),
                        review.userId(),
                        review.week().toString(),
                        Timestamp.from(review.weekStart()),
                        Timestamp.from(review.weekEnd()),
                        json(snapshot.figures()),
                        json(snapshot.topMistakes()),
                        snapshot.bestTradeId(),
                        snapshot.worstTradeId(),
                        review.notes().notes(),
                        review.notes().focusNextWeek(),
                        timestamp(review.completedAt()))
                == 1;
    }

    @Override
    public boolean update(WeeklyReview review, long expectedVersion, String actor) {
        var snapshot = review.snapshot();
        return jdbc.update(
                        "UPDATE journal.weekly_reviews SET figures = ?::jsonb, top_mistakes = ?::jsonb,"
                                + " best_trade_id = ?, worst_trade_id = ?, notes = ?, focus_next_week = ?,"
                                + " completed_at = ?, updated_at = ?, updated_by = ?, version = version + 1"
                                + " WHERE user_id = ? AND id = ? AND version = ?",
                        json(snapshot.figures()),
                        json(snapshot.topMistakes()),
                        snapshot.bestTradeId(),
                        snapshot.worstTradeId(),
                        review.notes().notes(),
                        review.notes().focusNextWeek(),
                        timestamp(review.completedAt()),
                        Timestamp.from(review.updatedAt()),
                        actor,
                        review.userId(),
                        review.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public List<WeekSnapshot.WeekTrade> closedTradesBetween(UUID userId, Instant from, Instant to) {
        var filter = new TradeFilter(Set.of(), null, null, TradeStatus.CLOSED, null, from, to);
        var condition = TradeFilterSql.of(userId, filter, "t");
        return jdbc.query(
                "SELECT t.id, t.r_multiple, t.net_result FROM journal.trades t WHERE " + condition.sql()
                        + " ORDER BY t.closed_at, t.id",
                (rs, row) -> new WeekSnapshot.WeekTrade(
                        rs.getObject("id", UUID.class), rs.getBigDecimal("r_multiple"), rs.getBigDecimal("net_result")),
                condition.args().toArray());
    }

    @Override
    public Map<UUID, TradeLink> tradeLinks(UUID userId, Set<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return Map.of();
        }
        var links = new HashMap<UUID, TradeLink>();
        var args = new ArrayList<Object>();
        args.add(userId);
        args.addAll(tradeIds);
        jdbc.query(
                "SELECT t.id, i.symbol, t.direction, t.r_multiple, t.net_result FROM journal.trades t"
                        + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id"
                        + " WHERE t.user_id = ? AND t.id IN ("
                        + String.join(", ", Collections.nCopies(tradeIds.size(), "?"))
                        + ")",
                rs -> {
                    var id = rs.getObject("id", UUID.class);
                    links.put(
                            id,
                            new TradeLink(
                                    id,
                                    rs.getString("symbol"),
                                    Direction.valueOf(rs.getString("direction")),
                                    rs.getBigDecimal("r_multiple"),
                                    rs.getBigDecimal("net_result")));
                },
                args.toArray());
        return links;
    }

    @Override
    public List<UUID> membersWithClosedTrades(Instant from, Instant to, UUID after, int limit) {
        return jdbc.queryForList(
                "SELECT DISTINCT user_id FROM journal.trades WHERE status = 'CLOSED'"
                        + " AND " + TradeFilterSql.entryTime("trades") + " >= ? AND "
                        + TradeFilterSql.entryTime("trades") + " < ?"
                        + " AND (?::uuid IS NULL OR user_id > ?::uuid) ORDER BY user_id LIMIT ?",
                UUID.class,
                Timestamp.from(from),
                Timestamp.from(to),
                after,
                after,
                limit);
    }

    @Override
    public List<ExportedWeeklyReview> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.weekly_reviews WHERE user_id = ? ORDER BY iso_week DESC",
                (rs, row) -> {
                    var review = review(rs);
                    var snapshot = review.snapshot();
                    return new ExportedWeeklyReview(
                            review.id(),
                            review.week().toString(),
                            review.weekStart(),
                            review.weekEnd(),
                            snapshot.figures(),
                            snapshot.topMistakes(),
                            snapshot.bestTradeId(),
                            snapshot.worstTradeId(),
                            review.notes().notes(),
                            review.notes().focusNextWeek(),
                            review.completedAt(),
                            review.createdAt(),
                            review.updatedAt());
                },
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.weekly_reviews WHERE user_id = ?", userId);
    }

    private WeeklyReview review(ResultSet rs) throws SQLException {
        var week = IsoWeek.parse(rs.getString("iso_week"))
                .orElseThrow(() -> new IllegalStateException("A stored weekly review has a malformed week"));
        var snapshot = new WeekSnapshot(
                read(rs.getString("figures"), WeekFigures.class),
                read(rs.getString("top_mistakes"), TOP_MISTAKES),
                rs.getObject("best_trade_id", UUID.class),
                rs.getObject("worst_trade_id", UUID.class));
        return new WeeklyReview(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                week,
                rs.getTimestamp("week_start").toInstant(),
                rs.getTimestamp("week_end").toInstant(),
                snapshot,
                new ReviewNotes(rs.getString("notes"), rs.getString("focus_next_week")),
                instant(rs, "completed_at"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A weekly review snapshot could not be written as JSON", e);
        }
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable snapshot of a stored weekly review", e);
        }
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable snapshot of a stored weekly review", e);
        }
    }
}
