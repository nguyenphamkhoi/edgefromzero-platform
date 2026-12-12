package com.edgefromzero.journal.trade.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.money.domain.Decimals;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.application.TradeListItem;
import com.edgefromzero.journal.trade.application.TradeStore;
import com.edgefromzero.journal.trade.application.TradeView;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.Execution;
import com.edgefromzero.journal.trade.domain.Exit;
import com.edgefromzero.journal.trade.domain.PlannedLevels;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeFigures;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.trade.domain.TradeTerms;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradeStore implements TradeStore {

    private static final String COLUMNS = "t.id, t.user_id, t.account_id, t.instrument_id, t.setup_id, t.direction,"
            + " t.status, t.timeframe, t.planned_entry, t.planned_sl, t.planned_tp, t.planned_size, t.opened_at,"
            + " t.closed_at, t.entry_price, t.size, t.initial_sl, t.initial_tp, t.final_sl, t.final_tp, t.commission,"
            + " t.swap, t.gross_result, t.net_result, t.initial_risk, t.r_multiple, t.rule_flags::text AS rule_flags,"
            + " t.source, t.import_batch_id, t.external_position_id, t.created_at, t.updated_at, t.version";
    private static final String ORDER = " ORDER BY " + TradeFilterSql.entryTime("t") + " DESC, t.id";
    private static final String TO_REVIEW_ORDER = " ORDER BY t.closed_at, t.id";
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcTradeStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<Trade> findOwned(UUID userId, UUID id) {
        var rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trades t WHERE t.user_id = ? AND t.id = ?",
                (rs, row) -> new Row(rs, this),
                userId,
                id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        var ids = List.of(id);
        return Optional.of(rows.get(0).trade(exitsOf(userId, ids), tagsOf(userId, ids)));
    }

    @Override
    public Optional<TradeView.Labels> labelsOf(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT a.name AS account_name, a.currency, i.symbol, s.name AS setup_name"
                                + " FROM journal.trades t"
                                + " JOIN journal.trading_accounts a ON a.id = t.account_id AND a.user_id = t.user_id"
                                + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id"
                                + " LEFT JOIN journal.setups s ON s.id = t.setup_id AND s.user_id = t.user_id"
                                + " WHERE t.user_id = ? AND t.id = ?",
                        (rs, row) -> new TradeView.Labels(
                                rs.getString("account_name"),
                                rs.getString("currency"),
                                rs.getString("symbol"),
                                rs.getString("setup_name")),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public List<TradeListItem> pageOf(UUID userId, TradeFilter filter, int page, int size) {
        var condition = TradeFilterSql.of(userId, filter, "t");
        var args = new ArrayList<>(condition.args());
        args.add(size);
        args.add((long) page * size);
        var rows = jdbc.query(
                "SELECT t.id, t.account_id, a.name AS account_name, t.instrument_id, i.symbol, t.direction, t.status,"
                        + " t.opened_at, t.closed_at, t.created_at, t.size, t.net_result, a.currency, t.r_multiple,"
                        + " t.setup_id, s.name AS setup_name, " + TradeFilterSql.toReview("t") + " AS to_review,"
                        + " t.rule_flags::text AS rule_flags"
                        + " FROM journal.trades t"
                        + " JOIN journal.trading_accounts a ON a.id = t.account_id AND a.user_id = t.user_id"
                        + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id"
                        + " LEFT JOIN journal.setups s ON s.id = t.setup_id AND s.user_id = t.user_id"
                        + " WHERE " + condition.sql() + (filter.toReview() ? TO_REVIEW_ORDER : ORDER)
                        + " LIMIT ? OFFSET ?",
                (rs, row) -> new TradeListItem(
                        rs.getObject("id", UUID.class),
                        rs.getObject("account_id", UUID.class),
                        rs.getString("account_name"),
                        rs.getObject("instrument_id", UUID.class),
                        rs.getString("symbol"),
                        Direction.valueOf(rs.getString("direction")),
                        TradeStatus.valueOf(rs.getString("status")),
                        instant(rs, "opened_at"),
                        instant(rs, "closed_at"),
                        rs.getTimestamp("created_at").toInstant(),
                        format(rs.getBigDecimal("size")),
                        format(rs.getBigDecimal("net_result")),
                        rs.getString("currency"),
                        format(rs.getBigDecimal("r_multiple")),
                        rs.getObject("setup_id", UUID.class),
                        rs.getString("setup_name"),
                        List.of(),
                        rs.getBoolean("to_review"),
                        strings(rs.getString("rule_flags"))),
                args.toArray());
        var tags = tagsOf(userId, rows.stream().map(TradeListItem::id).toList());
        return rows.stream()
                .map(item -> item.withTags(tags.getOrDefault(item.id(), List.of())))
                .toList();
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
    public void insert(Trade trade, String actor) {
        var terms = trade.terms();
        var execution = trade.execution();
        var planned = terms.planned();
        var figures = trade.figures();
        jdbc.update(
                "INSERT INTO journal.trades (id, created_at, updated_at, created_by, updated_by, version, user_id,"
                        + " account_id, instrument_id, setup_id, direction, status, timeframe, planned_entry,"
                        + " planned_sl, planned_tp, planned_size, opened_at, closed_at, entry_price, size, initial_sl,"
                        + " initial_tp, final_sl, final_tp, commission, swap, gross_result, net_result, initial_risk,"
                        + " r_multiple, rule_flags, source, import_batch_id, external_position_id)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
                        + " ?, ?, ?::jsonb, ?, ?, ?)",
                trade.id(),
                Timestamp.from(trade.createdAt()),
                Timestamp.from(trade.updatedAt()),
                actor,
                actor,
                trade.version(),
                trade.userId(),
                terms.accountId(),
                terms.instrumentId(),
                terms.setupId(),
                terms.direction().name(),
                trade.status().name(),
                terms.timeframe() == null ? null : terms.timeframe().name(),
                planned.entry(),
                planned.sl(),
                planned.tp(),
                planned.size(),
                execution == null ? null : Timestamp.from(execution.openedAt()),
                timestamp(trade.closedAt()),
                execution == null ? null : execution.entryPrice(),
                execution == null ? null : execution.size(),
                execution == null ? null : execution.initialSl(),
                execution == null ? null : execution.initialTp(),
                execution == null ? null : execution.finalSl(),
                execution == null ? null : execution.finalTp(),
                terms.commission(),
                terms.swap(),
                figures.grossResult(),
                figures.netResult(),
                figures.initialRisk(),
                figures.rMultiple(),
                json(trade.ruleFlags()),
                trade.source().name(),
                trade.importBatchId(),
                trade.externalPositionId());
        writeExits(trade, actor);
        writeTags(trade);
    }

    @Override
    public boolean update(Trade trade, long expectedVersion, String actor) {
        var terms = trade.terms();
        var execution = trade.execution();
        var planned = terms.planned();
        var figures = trade.figures();
        var updated = jdbc.update(
                "UPDATE journal.trades SET account_id = ?, instrument_id = ?, setup_id = ?, direction = ?, status = ?,"
                        + " timeframe = ?, planned_entry = ?, planned_sl = ?, planned_tp = ?, planned_size = ?,"
                        + " opened_at = ?, closed_at = ?, entry_price = ?, size = ?, initial_sl = ?, initial_tp = ?,"
                        + " final_sl = ?, final_tp = ?, commission = ?, swap = ?, gross_result = ?, net_result = ?,"
                        + " initial_risk = ?, r_multiple = ?, updated_at = ?, updated_by = ?, version = version + 1"
                        + " WHERE user_id = ? AND id = ? AND version = ?",
                terms.accountId(),
                terms.instrumentId(),
                terms.setupId(),
                terms.direction().name(),
                trade.status().name(),
                terms.timeframe() == null ? null : terms.timeframe().name(),
                planned.entry(),
                planned.sl(),
                planned.tp(),
                planned.size(),
                execution == null ? null : Timestamp.from(execution.openedAt()),
                timestamp(trade.closedAt()),
                execution == null ? null : execution.entryPrice(),
                execution == null ? null : execution.size(),
                execution == null ? null : execution.initialSl(),
                execution == null ? null : execution.initialTp(),
                execution == null ? null : execution.finalSl(),
                execution == null ? null : execution.finalTp(),
                terms.commission(),
                terms.swap(),
                figures.grossResult(),
                figures.netResult(),
                figures.initialRisk(),
                figures.rMultiple(),
                Timestamp.from(trade.updatedAt()),
                actor,
                trade.userId(),
                trade.id(),
                expectedVersion);
        if (updated != 1) {
            return false;
        }
        jdbc.update("DELETE FROM journal.trade_exits WHERE user_id = ? AND trade_id = ?", trade.userId(), trade.id());
        writeExits(trade, actor);
        var tags = terms.tags();
        if (tags.isEmpty()) {
            jdbc.update(
                    "DELETE FROM journal.trade_tags WHERE user_id = ? AND trade_id = ?", trade.userId(), trade.id());
        } else {
            jdbc.update(
                    "DELETE FROM journal.trade_tags WHERE user_id = ? AND trade_id = ? AND tag NOT IN ("
                            + placeholders(tags.size()) + ")",
                    concat(List.of(trade.userId(), trade.id()), tags));
        }
        writeTags(trade);
        return true;
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        return jdbc.update("DELETE FROM journal.trades WHERE user_id = ? AND id = ?", userId, id) == 1;
    }

    @Override
    public Map<String, Trade> findByPositions(UUID userId, UUID accountId, Collection<String> positionIds) {
        var found = new HashMap<String, Trade>();
        if (positionIds.isEmpty()) {
            return found;
        }
        var rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trades t WHERE t.user_id = ? AND t.account_id = ?"
                        + " AND t.external_position_id IN (" + placeholders(positionIds.size()) + ")",
                (rs, row) -> new Row(rs, this),
                concat(List.of(userId, accountId), positionIds));
        var ids = rows.stream().map(row -> row.id).toList();
        var exits = exitsOf(userId, ids);
        var tags = tagsOf(userId, ids);
        for (var row : rows) {
            found.put(row.externalPositionId, row.trade(exits, tags));
        }
        return found;
    }

    @Override
    public List<UUID> idsImportedBy(UUID userId, UUID importBatchId) {
        return jdbc.queryForList(
                "SELECT id FROM journal.trades WHERE user_id = ? AND import_batch_id = ?",
                UUID.class,
                userId,
                importBatchId);
    }

    @Override
    public List<UUID> deleteImportedBy(UUID userId, UUID importBatchId) {
        return jdbc.queryForList(
                "DELETE FROM journal.trades WHERE user_id = ? AND import_batch_id = ? RETURNING id",
                UUID.class,
                userId,
                importBatchId);
    }

    @Override
    public List<Trade> findAllOf(UUID userId) {
        var rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trades t WHERE t.user_id = ?" + ORDER,
                (rs, row) -> new Row(rs, this),
                userId);
        var exits = new HashMap<UUID, List<Exit>>();
        jdbc.query(
                "SELECT trade_id, exited_at, price, size, result, result_entered FROM journal.trade_exits"
                        + " WHERE user_id = ? ORDER BY trade_id, exited_at, id",
                rs -> {
                    exits.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                            .add(exit(rs));
                },
                userId);
        var tags = new HashMap<UUID, List<String>>();
        jdbc.query(
                "SELECT trade_id, tag FROM journal.trade_tags WHERE user_id = ? ORDER BY trade_id, tag",
                rs -> {
                    tags.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                            .add(rs.getString("tag"));
                },
                userId);
        return rows.stream().map(row -> row.trade(exits, tags)).toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        jdbc.update("DELETE FROM journal.trade_tags WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM journal.trade_exits WHERE user_id = ?", userId);
        return jdbc.update("DELETE FROM journal.trades WHERE user_id = ?", userId);
    }

    private void writeExits(Trade trade, String actor) {
        var now = Timestamp.from(trade.updatedAt());
        var rows = trade.exits().stream()
                .map(exit -> new Object[] {
                    Ids.newId(),
                    now,
                    now,
                    actor,
                    actor,
                    trade.userId(),
                    trade.id(),
                    Timestamp.from(exit.exitedAt()),
                    exit.price(),
                    exit.size(),
                    exit.result(),
                    exit.resultEntered()
                })
                .toList();
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO journal.trade_exits (id, created_at, updated_at, created_by, updated_by, user_id,"
                            + " trade_id, exited_at, price, size, result, result_entered)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    rows);
        }
    }

    private void writeTags(Trade trade) {
        var now = Timestamp.from(trade.updatedAt());
        var rows = trade.terms().tags().stream()
                .map(tag -> new Object[] {trade.id(), tag, trade.userId(), now})
                .toList();
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO journal.trade_tags (trade_id, tag, user_id, created_at) VALUES (?, ?, ?, ?)"
                            + " ON CONFLICT (trade_id, tag) DO NOTHING",
                    rows);
        }
    }

    private Map<UUID, List<Exit>> exitsOf(UUID userId, Collection<UUID> tradeIds) {
        var exits = new HashMap<UUID, List<Exit>>();
        if (tradeIds.isEmpty()) {
            return exits;
        }
        jdbc.query(
                "SELECT trade_id, exited_at, price, size, result, result_entered FROM journal.trade_exits"
                        + " WHERE user_id = ? AND trade_id IN (" + placeholders(tradeIds.size()) + ")"
                        + " ORDER BY exited_at, id",
                rs -> {
                    exits.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                            .add(exit(rs));
                },
                concat(List.of(userId), tradeIds));
        return exits;
    }

    private Map<UUID, List<String>> tagsOf(UUID userId, Collection<UUID> tradeIds) {
        var tags = new HashMap<UUID, List<String>>();
        if (tradeIds.isEmpty()) {
            return tags;
        }
        jdbc.query(
                "SELECT trade_id, tag FROM journal.trade_tags WHERE user_id = ? AND trade_id IN ("
                        + placeholders(tradeIds.size()) + ") ORDER BY tag",
                rs -> {
                    tags.computeIfAbsent(rs.getObject("trade_id", UUID.class), key -> new ArrayList<>())
                            .add(rs.getString("tag"));
                },
                concat(List.of(userId), tradeIds));
        return tags;
    }

    private static Exit exit(ResultSet rs) throws SQLException {
        return new Exit(
                rs.getTimestamp("exited_at").toInstant(),
                rs.getBigDecimal("price"),
                rs.getBigDecimal("size"),
                rs.getBigDecimal("result"),
                rs.getBoolean("result_entered"));
    }

    private static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }

    private static Object[] concat(List<?> first, Collection<?> rest) {
        var all = new ArrayList<Object>(first);
        all.addAll(rest);
        return all.toArray();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static String format(BigDecimal value) {
        return value == null ? null : Decimals.format(value);
    }

    private String json(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A trade list could not be written as JSON", e);
        }
    }

    private List<String> strings(String json) {
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable list of a stored trade", e);
        }
    }

    /** The columns of one {@code trades} row, read before its Exits and Tags are known. */
    private static final class Row {

        private final UUID id;
        private final UUID userId;
        private final TradeStatus status;
        private final TradeSource source;
        private final UUID importBatchId;
        private final String externalPositionId;
        private final List<String> ruleFlags;
        private final UUID accountId;
        private final UUID instrumentId;
        private final UUID setupId;
        private final Direction direction;
        private final Timeframe timeframe;
        private final PlannedLevels planned;
        private final BigDecimal commission;
        private final BigDecimal swap;
        private final Execution execution;
        private final Instant closedAt;
        private final TradeFigures figures;
        private final Instant createdAt;
        private final Instant updatedAt;
        private final long version;

        Row(ResultSet rs, JdbcTradeStore store) throws SQLException {
            id = rs.getObject("id", UUID.class);
            userId = rs.getObject("user_id", UUID.class);
            status = TradeStatus.valueOf(rs.getString("status"));
            source = TradeSource.valueOf(rs.getString("source"));
            importBatchId = rs.getObject("import_batch_id", UUID.class);
            externalPositionId = rs.getString("external_position_id");
            ruleFlags = store.strings(rs.getString("rule_flags"));
            accountId = rs.getObject("account_id", UUID.class);
            instrumentId = rs.getObject("instrument_id", UUID.class);
            setupId = rs.getObject("setup_id", UUID.class);
            direction = Direction.valueOf(rs.getString("direction"));
            var frame = rs.getString("timeframe");
            timeframe = frame == null ? null : Timeframe.valueOf(frame);
            planned = new PlannedLevels(
                    rs.getBigDecimal("planned_entry"),
                    rs.getBigDecimal("planned_sl"),
                    rs.getBigDecimal("planned_tp"),
                    rs.getBigDecimal("planned_size"));
            commission = rs.getBigDecimal("commission");
            swap = rs.getBigDecimal("swap");
            var openedAt = instant(rs, "opened_at");
            execution = openedAt == null
                    ? null
                    : new Execution(
                            openedAt,
                            rs.getBigDecimal("entry_price"),
                            rs.getBigDecimal("size"),
                            rs.getBigDecimal("initial_sl"),
                            rs.getBigDecimal("initial_tp"),
                            rs.getBigDecimal("final_sl"),
                            rs.getBigDecimal("final_tp"));
            closedAt = instant(rs, "closed_at");
            figures = new TradeFigures(
                    rs.getBigDecimal("gross_result"),
                    rs.getBigDecimal("net_result"),
                    rs.getBigDecimal("initial_risk"),
                    rs.getBigDecimal("r_multiple"));
            createdAt = rs.getTimestamp("created_at").toInstant();
            updatedAt = rs.getTimestamp("updated_at").toInstant();
            version = rs.getLong("version");
        }

        Trade trade(Map<UUID, List<Exit>> exits, Map<UUID, List<String>> tags) {
            var terms = new TradeTerms(
                    accountId,
                    instrumentId,
                    setupId,
                    direction,
                    timeframe,
                    planned,
                    commission,
                    swap,
                    tags.getOrDefault(id, List.of()));
            return new Trade(
                    id,
                    userId,
                    source,
                    importBatchId,
                    externalPositionId,
                    ruleFlags,
                    status,
                    terms,
                    execution,
                    exits.getOrDefault(id, List.of()),
                    closedAt,
                    figures,
                    createdAt,
                    updatedAt,
                    version);
        }
    }
}
