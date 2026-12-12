package com.edgefromzero.journal.trade.infrastructure;

import com.edgefromzero.journal.trade.application.TradeFilter;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The SQL of a {@link TradeFilter} on {@code journal.trades} (decision 11), shared by every query that filters Trades
 * (the list here; analytics, the CSV export, rule alerts and the weekly review later). The condition always starts with
 * the owner ({@code user_id = ?}), so an id of another member matches nothing.
 */
public final class TradeFilterSql {

    /** A {@code WHERE} condition (without the keyword) and its arguments in order. */
    public record Condition(String sql, List<Object> args) {}

    private TradeFilterSql() {}

    /** The condition on the Trades table aliased {@code t} for the owner {@code userId}. */
    public static Condition of(UUID userId, TradeFilter filter, String t) {
        var sql = new StringBuilder(t + ".user_id = ?");
        var args = new ArrayList<Object>();
        args.add(userId);
        if (!filter.accountIds().isEmpty()) {
            sql.append(" AND ")
                    .append(t)
                    .append(".account_id IN (")
                    .append(String.join(
                            ", ",
                            java.util.Collections.nCopies(filter.accountIds().size(), "?")))
                    .append(')');
            args.addAll(filter.accountIds().stream().sorted().toList());
        }
        if (filter.instrumentId() != null) {
            sql.append(" AND ").append(t).append(".instrument_id = ?");
            args.add(filter.instrumentId());
        }
        if (filter.setupId() != null) {
            sql.append(" AND ").append(t).append(".setup_id = ?");
            args.add(filter.setupId());
        }
        if (filter.status() != null) {
            sql.append(" AND ").append(t).append(".status = ?");
            args.add(filter.status().name());
        }
        if (filter.tag() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM journal.trade_tags ft WHERE ft.trade_id = ")
                    .append(t)
                    .append(".id AND ft.user_id = ")
                    .append(t)
                    .append(".user_id AND ft.tag = ?)");
            args.add(filter.tag());
        }
        if (filter.from() != null) {
            sql.append(" AND ").append(entryTime(t)).append(" >= ?");
            args.add(Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND ").append(entryTime(t)).append(" < ?");
            args.add(Timestamp.from(filter.to()));
        }
        if (filter.toReview()) {
            sql.append(" AND ").append(toReview(t));
        }
        return new Condition(sql.toString(), List.copyOf(args));
    }

    /** JRN-08, decision 22: the Trade is {@code CLOSED} and has no Review. */
    public static String toReview(String t) {
        return "(" + t
                + ".status = 'CLOSED' AND NOT EXISTS (SELECT 1 FROM journal.trade_reviews tr WHERE tr.trade_id = " + t
                + ".id AND tr.user_id = " + t + ".user_id))";
    }

    /** The entry time of a Trade: {@code opened_at}, a planned or cancelled Trade's {@code created_at}. */
    public static String entryTime(String t) {
        return "coalesce(" + t + ".opened_at, " + t + ".created_at)";
    }
}
