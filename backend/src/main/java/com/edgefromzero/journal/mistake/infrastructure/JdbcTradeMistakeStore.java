package com.edgefromzero.journal.mistake.infrastructure;

import com.edgefromzero.journal.mistake.application.TradeMistakeStore;
import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import com.edgefromzero.journal.money.domain.Decimals;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradeMistakeStore implements TradeMistakeStore {

    private final JdbcTemplate jdbc;

    JdbcTradeMistakeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean lockTrade(UUID userId, UUID tradeId) {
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
    public List<TradeMistakeView> ofTrade(UUID userId, UUID tradeId) {
        return jdbc.query(
                "SELECT m.id, m.mistake_group, m.name, m.retired, tm.cost_r FROM journal.trade_mistakes tm"
                        + " JOIN journal.mistakes m ON m.id = tm.mistake_id AND m.user_id = tm.user_id"
                        + " WHERE tm.user_id = ? AND tm.trade_id = ?"
                        + " ORDER BY CASE m.mistake_group WHEN 'PLAN' THEN 0 WHEN 'EXECUTION' THEN 1"
                        + " WHEN 'RISK' THEN 2 ELSE 3 END, lower(m.name), m.id",
                (rs, row) -> {
                    var cost = rs.getBigDecimal("cost_r");
                    return new TradeMistakeView(
                            rs.getObject("id", UUID.class),
                            MistakeGroup.valueOf(rs.getString("mistake_group")),
                            rs.getString("name"),
                            cost == null ? null : Decimals.format(cost),
                            rs.getBoolean("retired"));
                },
                userId,
                tradeId);
    }

    @Override
    public Set<UUID> mistakeIdsOf(UUID userId, UUID tradeId) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT mistake_id FROM journal.trade_mistakes WHERE user_id = ? AND trade_id = ?",
                UUID.class,
                userId,
                tradeId));
    }

    @Override
    public void replace(UUID userId, UUID tradeId, List<ChosenMistake> choices, Instant now) {
        var kept = choices.stream().map(ChosenMistake::mistakeId).toArray(UUID[]::new);
        jdbc.update(con -> {
            var statement = con.prepareStatement("DELETE FROM journal.trade_mistakes"
                    + " WHERE user_id = ? AND trade_id = ? AND NOT (mistake_id = ANY (?))");
            statement.setObject(1, userId);
            statement.setObject(2, tradeId);
            statement.setArray(3, con.createArrayOf("uuid", kept));
            return statement;
        });
        for (var choice : choices) {
            jdbc.update(
                    "INSERT INTO journal.trade_mistakes (trade_id, mistake_id, user_id, cost_r, created_at)"
                            + " VALUES (?, ?, ?, ?, ?)"
                            + " ON CONFLICT (trade_id, mistake_id) DO UPDATE SET cost_r = EXCLUDED.cost_r",
                    tradeId,
                    choice.mistakeId(),
                    userId,
                    choice.costR(),
                    Timestamp.from(now));
        }
    }
}
