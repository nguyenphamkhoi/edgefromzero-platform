package com.edgefromzero.journal.rule.infrastructure;

import com.edgefromzero.journal.money.domain.Decimals;
import com.edgefromzero.journal.rule.application.ExportedRuleAlert;
import com.edgefromzero.journal.rule.application.RuleAlertStore;
import com.edgefromzero.journal.rule.application.RuleAlertSummary;
import com.edgefromzero.journal.rule.application.RuleAlertView;
import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.rule.domain.RuleCheck;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import com.edgefromzero.journal.trade.infrastructure.TradeFilterSql;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRuleAlertStore implements RuleAlertStore {

    /** The alerts joined with their Trades, accounts and Instruments, all of one owner. */
    private static final String FROM = " FROM journal.rule_alerts a"
            + " JOIN journal.trades t ON t.id = a.trade_id AND t.user_id = a.user_id"
            + " JOIN journal.trading_accounts acc ON acc.id = t.account_id AND acc.user_id = t.user_id"
            + " JOIN journal.instruments i ON i.id = t.instrument_id AND i.user_id = t.user_id";

    private final JdbcTemplate jdbc;

    JdbcRuleAlertStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<RuleCheck.OtherTrade> othersAround(
            UUID userId, UUID tradeId, Instant openedAt, RuleCheck.Window window) {
        var parts = new ArrayList<String>();
        var args = new ArrayList<Object>(List.of(userId, tradeId));
        var entry = Timestamp.from(openedAt);
        if (window.dayFrom() != null) {
            parts.add("(opened_at >= ? AND opened_at <= ?)");
            args.add(Timestamp.from(window.dayFrom()));
            args.add(entry);
        }
        if (window.lossFrom() != null) {
            parts.add("(status = 'CLOSED' AND net_result < 0 AND closed_at > ? AND closed_at < ?)");
            args.add(Timestamp.from(window.lossFrom()));
            args.add(entry);
        }
        if (parts.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                "SELECT id, opened_at, closed_at, net_result FROM journal.trades WHERE user_id = ? AND id <> ?"
                        + " AND status IN ('OPEN', 'CLOSED') AND (" + String.join(" OR ", parts) + ")",
                (rs, row) -> new RuleCheck.OtherTrade(
                        rs.getObject("id", UUID.class),
                        instant(rs, "opened_at"),
                        instant(rs, "closed_at"),
                        rs.getBigDecimal("net_result")),
                args.toArray());
    }

    @Override
    public boolean insert(UUID id, UUID userId, UUID tradeId, Rule rule, int limit, Instant createdAt) {
        var written = jdbc.update(
                "INSERT INTO journal.rule_alerts (id, user_id, trade_id, rule, limit_value, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT ON CONSTRAINT rule_alerts_trade_rule_uq DO NOTHING",
                id,
                userId,
                tradeId,
                rule.name(),
                limit,
                Timestamp.from(createdAt));
        if (written == 0) {
            return false;
        }
        jdbc.update(
                "UPDATE journal.trades SET rule_flags = rule_flags || jsonb_build_array(?::text)"
                        + " WHERE user_id = ? AND id = ? AND NOT rule_flags @> jsonb_build_array(?::text)",
                rule.name(),
                userId,
                tradeId,
                rule.name());
        return true;
    }

    @Override
    public List<RuleAlertView> page(UUID userId, TradeFilter filter, Rule rule, int page, int size) {
        var condition = condition(userId, filter, rule);
        var args = new ArrayList<>(condition.args());
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                "SELECT a.id, a.rule, a.limit_value, a.created_at, t.id AS trade_id, i.symbol, t.direction,"
                        + " t.opened_at, t.status, t.net_result, acc.currency, t.r_multiple"
                        + FROM + " WHERE " + condition.sql()
                        + " ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?",
                (rs, row) -> new RuleAlertView(
                        rs.getObject("id", UUID.class),
                        Rule.valueOf(rs.getString("rule")),
                        rs.getInt("limit_value"),
                        rs.getTimestamp("created_at").toInstant(),
                        new RuleAlertView.AlertedTrade(
                                rs.getObject("trade_id", UUID.class),
                                rs.getString("symbol"),
                                Direction.valueOf(rs.getString("direction")),
                                rs.getTimestamp("opened_at").toInstant(),
                                TradeStatus.valueOf(rs.getString("status")),
                                format(rs.getBigDecimal("net_result")),
                                rs.getString("currency"),
                                format(rs.getBigDecimal("r_multiple")))),
                args.toArray());
    }

    @Override
    public long count(UUID userId, TradeFilter filter, Rule rule) {
        var condition = condition(userId, filter, rule);
        var count = jdbc.queryForObject(
                "SELECT count(*)" + FROM + " WHERE " + condition.sql(),
                Long.class,
                condition.args().toArray());
        return count == null ? 0 : count;
    }

    @Override
    public List<RuleAlertSummary> summary(UUID userId, TradeFilter filter) {
        var condition = condition(userId, filter, null);
        return jdbc.query(
                "SELECT a.rule, count(*) AS alerts,"
                        + " count(*) FILTER (WHERE t.status = 'CLOSED') AS closed,"
                        + " count(*) FILTER (WHERE t.status = 'CLOSED' AND t.net_result > 0) AS wins,"
                        + " count(*) FILTER (WHERE t.status = 'CLOSED' AND t.net_result < 0) AS losses,"
                        + " sum(t.r_multiple) FILTER (WHERE t.status = 'CLOSED') AS total_r,"
                        + " sum(t.net_result) FILTER (WHERE t.status = 'CLOSED') AS net,"
                        + " count(DISTINCT acc.currency) FILTER (WHERE t.status = 'CLOSED') AS currencies,"
                        + " min(acc.currency) FILTER (WHERE t.status = 'CLOSED') AS currency"
                        + FROM + " WHERE " + condition.sql() + " GROUP BY a.rule",
                (rs, row) -> {
                    var oneCurrency = rs.getInt("currencies") == 1;
                    return new RuleAlertSummary(
                            Rule.valueOf(rs.getString("rule")),
                            rs.getLong("alerts"),
                            rs.getLong("closed"),
                            rs.getLong("wins"),
                            rs.getLong("losses"),
                            format(rs.getBigDecimal("total_r")),
                            oneCurrency ? format(rs.getBigDecimal("net")) : null,
                            oneCurrency ? rs.getString("currency") : null);
                },
                condition.args().toArray());
    }

    @Override
    public List<ExportedRuleAlert> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT id, trade_id, rule, limit_value, created_at FROM journal.rule_alerts WHERE user_id = ?"
                        + " ORDER BY created_at DESC, id DESC",
                (rs, row) -> new ExportedRuleAlert(
                        rs.getObject("id", UUID.class),
                        rs.getObject("trade_id", UUID.class),
                        Rule.valueOf(rs.getString("rule")),
                        rs.getInt("limit_value"),
                        rs.getTimestamp("created_at").toInstant()),
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.rule_alerts WHERE user_id = ?", userId);
    }

    /** The Trade filter on {@code t} (which starts with the owner), and the rule when chosen. */
    private static TradeFilterSql.Condition condition(UUID userId, TradeFilter filter, Rule rule) {
        var trades = TradeFilterSql.of(userId, filter, "t");
        if (rule == null) {
            return trades;
        }
        var args = new ArrayList<>(trades.args());
        args.add(rule.name());
        return new TradeFilterSql.Condition(trades.sql() + " AND a.rule = ?", List.copyOf(args));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static String format(BigDecimal value) {
        return value == null ? null : Decimals.format(value);
    }
}
