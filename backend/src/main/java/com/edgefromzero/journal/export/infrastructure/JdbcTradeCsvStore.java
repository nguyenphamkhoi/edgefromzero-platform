package com.edgefromzero.journal.export.infrastructure;

import com.edgefromzero.journal.export.application.TradeCsvRow;
import com.edgefromzero.journal.export.application.TradeCsvRow.ChecklistPart;
import com.edgefromzero.journal.export.application.TradeCsvRow.ExitPart;
import com.edgefromzero.journal.export.application.TradeCsvRow.MistakePart;
import com.edgefromzero.journal.export.application.TradeCsvStore;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.infrastructure.TradeFilterSql;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.jdbc.core.ArgumentPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

/**
 * The reads of the CSV export (JRN-14): one query over the Trades with their account, Instrument, Setup, Plan and Review
 * (each at most one per Trade), read with a fetch size so PostgreSQL hands the rows over in portions inside the
 * transaction, and per batch one query each for the Exits, Tags, checklist answers, Mistakes and image counts of the
 * batch's Trades. Every query names the owner.
 */
@Repository
class JdbcTradeCsvStore implements TradeCsvStore {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcTradeCsvStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public long count(UUID userId, TradeFilter filter) {
        var condition = TradeFilterSql.of(userId, filter, "t");
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.trades t WHERE " + condition.sql(),
                Long.class,
                condition.args().toArray());
        return count == null ? 0 : count;
    }

    @Override
    public void stream(UUID userId, TradeFilter filter, int batchSize, Consumer<List<TradeCsvRow>> batch) {
        var condition = TradeFilterSql.of(userId, filter, "t");
        var sql = "SELECT t.id, a.name AS account_name, a.currency, i.symbol, t.direction, t.status, t.timeframe,"
                + " s.name AS setup_name, t.planned_entry, t.planned_sl, t.planned_tp, t.planned_size, t.opened_at,"
                + " t.entry_price, t.size, t.initial_sl, t.initial_tp, t.final_sl, t.final_tp, t.closed_at,"
                + " t.commission, t.swap, t.gross_result, t.net_result, t.initial_risk, t.r_multiple, t.source,"
                + " t.external_position_id, t.rule_flags::text AS rule_flags, p.thesis,"
                + " p.confluences::text AS confluences, p.htf_context, p.rationale, p.invalidation, p.confidence,"
                + " p.emotions_before::text AS emotions_before, p.emotion_before_intensity, r.plan_followed,"
                + " r.emotions_after::text AS emotions_after, r.emotion_after_intensity, r.went_well, r.lesson,"
                + " r.lesson_post_id"
                + " FROM journal.trades t"
                + " JOIN journal.trading_accounts a ON a.id = t.account_id AND a.user_id = t.user_id"
                + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id"
                + " LEFT JOIN journal.setups s ON s.id = t.setup_id AND s.user_id = t.user_id"
                + " LEFT JOIN journal.trade_plans p ON p.trade_id = t.id AND p.user_id = t.user_id"
                + " LEFT JOIN journal.trade_reviews r ON r.trade_id = t.id AND r.user_id = t.user_id"
                + " WHERE " + condition.sql()
                + " ORDER BY " + TradeFilterSql.entryTime("t") + " DESC, t.id";
        var pending = new ArrayList<TradeCsvRow>(batchSize);
        RowCallbackHandler handler = rs -> {
            pending.add(head(rs));
            if (pending.size() == batchSize) {
                batch.accept(withChildren(userId, pending));
                pending.clear();
            }
        };
        jdbc.query(
                connection -> {
                    var statement =
                            connection.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
                    statement.setFetchSize(batchSize);
                    new ArgumentPreparedStatementSetter(condition.args().toArray()).setValues(statement);
                    return statement;
                },
                handler);
        if (!pending.isEmpty()) {
            batch.accept(withChildren(userId, pending));
        }
    }

    private TradeCsvRow head(ResultSet rs) throws SQLException {
        return new TradeCsvRow(
                rs.getObject("id", UUID.class),
                rs.getString("account_name"),
                rs.getString("currency"),
                rs.getString("symbol"),
                rs.getString("direction"),
                rs.getString("status"),
                rs.getString("timeframe"),
                rs.getString("setup_name"),
                rs.getBigDecimal("planned_entry"),
                rs.getBigDecimal("planned_sl"),
                rs.getBigDecimal("planned_tp"),
                rs.getBigDecimal("planned_size"),
                instant(rs, "opened_at"),
                rs.getBigDecimal("entry_price"),
                rs.getBigDecimal("size"),
                rs.getBigDecimal("initial_sl"),
                rs.getBigDecimal("initial_tp"),
                rs.getBigDecimal("final_sl"),
                rs.getBigDecimal("final_tp"),
                List.of(),
                instant(rs, "closed_at"),
                rs.getBigDecimal("commission"),
                rs.getBigDecimal("swap"),
                rs.getBigDecimal("gross_result"),
                rs.getBigDecimal("net_result"),
                rs.getBigDecimal("initial_risk"),
                rs.getBigDecimal("r_multiple"),
                rs.getString("source"),
                rs.getString("external_position_id"),
                List.of(),
                strings(rs.getString("rule_flags")),
                rs.getString("thesis"),
                strings(rs.getString("confluences")),
                rs.getString("htf_context"),
                rs.getString("rationale"),
                rs.getString("invalidation"),
                integer(rs, "confidence"),
                strings(rs.getString("emotions_before")),
                integer(rs, "emotion_before_intensity"),
                List.of(),
                rs.getString("plan_followed"),
                List.of(),
                strings(rs.getString("emotions_after")),
                integer(rs, "emotion_after_intensity"),
                rs.getString("went_well"),
                rs.getString("lesson"),
                rs.getObject("lesson_post_id", UUID.class),
                0);
    }

    /** The batch's Trades with their children: five queries for the whole batch. */
    private List<TradeCsvRow> withChildren(UUID userId, List<TradeCsvRow> heads) {
        var ids = heads.stream().map(TradeCsvRow::id).toArray(UUID[]::new);
        var exits = grouped(
                userId,
                ids,
                "SELECT trade_id, exited_at, price, size FROM journal.trade_exits"
                        + " WHERE user_id = ? AND trade_id = ANY (?) ORDER BY trade_id, exited_at, id",
                rs -> new ExitPart(
                        rs.getTimestamp("exited_at").toInstant(), rs.getBigDecimal("price"), rs.getBigDecimal("size")));
        var tags = grouped(
                userId,
                ids,
                "SELECT trade_id, tag FROM journal.trade_tags WHERE user_id = ? AND trade_id = ANY (?)"
                        + " ORDER BY trade_id, tag",
                rs -> rs.getString("tag"));
        var checklist = grouped(
                userId,
                ids,
                "SELECT trade_id, item_text, answer FROM journal.trade_checklist_answers"
                        + " WHERE user_id = ? AND trade_id = ANY (?) ORDER BY trade_id, position, item_key",
                rs -> new ChecklistPart(rs.getString("item_text"), rs.getString("answer")));
        var mistakes = grouped(
                userId,
                ids,
                "SELECT tm.trade_id, m.name, tm.cost_r FROM journal.trade_mistakes tm"
                        + " JOIN journal.mistakes m ON m.id = tm.mistake_id AND m.user_id = tm.user_id"
                        + " WHERE tm.user_id = ? AND tm.trade_id = ANY (?)"
                        + " ORDER BY tm.trade_id, CASE m.mistake_group WHEN 'PLAN' THEN 0 WHEN 'EXECUTION' THEN 1"
                        + " WHEN 'RISK' THEN 2 ELSE 3 END, lower(m.name), m.id",
                rs -> new MistakePart(rs.getString("name"), rs.getBigDecimal("cost_r")));
        var images = grouped(
                userId,
                ids,
                "SELECT trade_id, count(*) AS images FROM journal.trade_images"
                        + " WHERE user_id = ? AND trade_id = ANY (?) GROUP BY trade_id",
                rs -> rs.getInt("images"));
        return heads.stream()
                .map(head -> head.withChildren(
                        exits.getOrDefault(head.id(), List.of()),
                        tags.getOrDefault(head.id(), List.of()),
                        checklist.getOrDefault(head.id(), List.of()),
                        mistakes.getOrDefault(head.id(), List.of()),
                        images.getOrDefault(head.id(), List.of(0)).get(0)))
                .toList();
    }

    @FunctionalInterface
    private interface Reader<T> {
        T read(ResultSet rs) throws SQLException;
    }

    /** The rows of {@code sql} (the owner first, then the Trade ids as a {@code uuid[]}), grouped by {@code trade_id}. */
    private <T> Map<UUID, List<T>> grouped(UUID userId, UUID[] ids, String sql, Reader<T> reader) {
        var grouped = new HashMap<UUID, List<T>>();
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(sql);
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("uuid", ids));
                    return statement;
                },
                (RowCallbackHandler)
                        rs -> grouped.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                                .add(reader.read(rs)));
        return grouped;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        var value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private List<String> strings(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable list of a stored trade", e);
        }
    }
}
