package com.edgefromzero.journal.checklist.infrastructure;

import com.edgefromzero.journal.checklist.application.ChecklistStore;
import com.edgefromzero.journal.checklist.domain.ClosedTrade;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcChecklistStore implements ChecklistStore {

    /**
     * The latest Closed trades as a sub-select (index {@code trades_user_closed_idx}), each joined with its Mistakes that
     * are not retired; a Trade without one gives one row with a null Mistake. At most 30 × 20 rows.
     */
    private static final String LATEST_CLOSED = "SELECT t.id AS trade_id, t.closed_at, m.id AS mistake_id, m.name"
            + " FROM (SELECT id, closed_at FROM journal.trades WHERE user_id = ? AND status = 'CLOSED'"
            + " ORDER BY closed_at DESC, id DESC LIMIT ?) t"
            + " LEFT JOIN journal.trade_mistakes tm ON tm.trade_id = t.id AND tm.user_id = ?"
            + " LEFT JOIN journal.mistakes m ON m.id = tm.mistake_id AND m.user_id = tm.user_id AND NOT m.retired"
            + " ORDER BY t.closed_at DESC, t.id DESC";

    private final JdbcTemplate jdbc;

    JdbcChecklistStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ClosedTrade> latestClosedTrades(UUID userId, int limit) {
        var trades = new LinkedHashMap<UUID, Row>();
        jdbc.query(
                LATEST_CLOSED,
                rs -> {
                    var tradeId = rs.getObject("trade_id", UUID.class);
                    var closedAt = rs.getTimestamp("closed_at").toInstant();
                    var row = trades.computeIfAbsent(tradeId, id -> new Row(closedAt, new ArrayList<>()));
                    var mistakeId = rs.getObject("mistake_id", UUID.class);
                    if (mistakeId != null) {
                        row.mistakes().add(new ClosedTrade.UsedMistake(mistakeId, rs.getString("name")));
                    }
                },
                userId,
                limit,
                userId);
        return trades.entrySet().stream()
                .map(e -> new ClosedTrade(
                        e.getKey(), e.getValue().closedAt(), e.getValue().mistakes()))
                .toList();
    }

    private record Row(Instant closedAt, List<ClosedTrade.UsedMistake> mistakes) {}
}
