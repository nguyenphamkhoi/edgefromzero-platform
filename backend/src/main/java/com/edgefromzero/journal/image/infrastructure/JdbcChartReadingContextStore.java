package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.image.application.ChartReadingContextStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcChartReadingContextStore implements ChartReadingContextStore {

    private final JdbcTemplate jdbc;

    JdbcChartReadingContextStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Integer> serverOffsetMinutesOf(UUID userId, UUID tradeId) {
        return jdbc
                .queryForList(
                        "SELECT a.server_utc_offset_minutes FROM journal.trades t"
                                + " JOIN journal.trading_accounts a ON a.id = t.account_id AND a.user_id = t.user_id"
                                + " WHERE t.user_id = ? AND t.id = ?",
                        Integer.class,
                        userId,
                        tradeId)
                .stream()
                .findFirst();
    }

    @Override
    public List<String> instrumentSymbolsOf(UUID userId) {
        return jdbc.queryForList(
                "SELECT symbol FROM journal.instruments WHERE user_id = ? ORDER BY symbol", String.class, userId);
    }
}
