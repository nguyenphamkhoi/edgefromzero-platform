package com.edgefromzero.journal.analytics.infrastructure;

import com.edgefromzero.journal.analytics.application.AnalyticsQuery;
import com.edgefromzero.journal.analytics.domain.ClosedTrade;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.infrastructure.TradeFilterSql;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The Analytics projection in one query: the filter's Closed trades (at most {@code limit}, in closing order) with
 * their account's currency, Setup and Instrument, joined with their Mistakes (one row per Trade and Mistake, a Trade
 * without one on a row of its own), grouped back into Trades here. A merged Mistake's rows already point at the target
 * (decision 21), so every Mistake shows by its current row.
 */
@Repository
class JdbcAnalyticsQuery implements AnalyticsQuery {

    private final JdbcTemplate jdbc;

    JdbcAnalyticsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ClosedTrade> closedTrades(UUID userId, TradeFilter filter, int limit) {
        var condition = TradeFilterSql.of(userId, filter, "t");
        var sql = "WITH ft AS (SELECT t.id, t.user_id, t.opened_at, t.closed_at, t.net_result, t.r_multiple,"
                + " acc.currency, t.setup_id, s.name AS setup_name, t.instrument_id, i.symbol"
                + " FROM journal.trades t"
                + " JOIN journal.trading_accounts acc ON acc.id = t.account_id AND acc.user_id = t.user_id"
                + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id"
                + " LEFT JOIN journal.setups s ON s.id = t.setup_id AND s.user_id = t.user_id"
                + " WHERE " + condition.sql() + " AND t.status = 'CLOSED'"
                + " ORDER BY t.closed_at, t.id LIMIT ?)"
                + " SELECT ft.*, tm.mistake_id, tm.cost_r, m.name AS mistake_name, m.mistake_group FROM ft"
                + " LEFT JOIN journal.trade_mistakes tm ON tm.trade_id = ft.id AND tm.user_id = ft.user_id"
                + " LEFT JOIN journal.mistakes m ON m.id = tm.mistake_id AND m.user_id = tm.user_id"
                + " ORDER BY ft.closed_at, ft.id, lower(m.name), tm.mistake_id";
        var args = new ArrayList<>(condition.args());
        args.add(limit);
        var trades = new LinkedHashMap<UUID, Row>();
        jdbc.query(
                sql,
                rs -> {
                    var id = rs.getObject("id", UUID.class);
                    var row = trades.get(id);
                    if (row == null) {
                        row = new Row(rs);
                        trades.put(id, row);
                    }
                    var mistakeId = rs.getObject("mistake_id", UUID.class);
                    if (mistakeId != null) {
                        row.mistakes.add(new ClosedTrade.TradeMistake(
                                mistakeId,
                                rs.getString("mistake_name"),
                                rs.getString("mistake_group"),
                                rs.getBigDecimal("cost_r")));
                    }
                },
                args.toArray());
        return trades.values().stream().map(Row::trade).toList();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** The columns of one Trade while its Mistakes are collected. */
    private static final class Row {

        private final UUID id;
        private final Instant openedAt;
        private final Instant closedAt;
        private final BigDecimal netResult;
        private final BigDecimal rMultiple;
        private final String currency;
        private final UUID setupId;
        private final String setupName;
        private final UUID instrumentId;
        private final String symbol;
        private final List<ClosedTrade.TradeMistake> mistakes = new ArrayList<>();

        private Row(ResultSet rs) throws SQLException {
            id = rs.getObject("id", UUID.class);
            openedAt = instant(rs, "opened_at");
            closedAt = instant(rs, "closed_at");
            netResult = rs.getBigDecimal("net_result");
            rMultiple = rs.getBigDecimal("r_multiple");
            currency = rs.getString("currency");
            setupId = rs.getObject("setup_id", UUID.class);
            setupName = rs.getString("setup_name");
            instrumentId = rs.getObject("instrument_id", UUID.class);
            symbol = rs.getString("symbol");
        }

        private ClosedTrade trade() {
            return new ClosedTrade(
                    id,
                    openedAt,
                    closedAt,
                    netResult,
                    rMultiple,
                    currency,
                    setupId,
                    setupName,
                    instrumentId,
                    symbol,
                    mistakes);
        }
    }
}
