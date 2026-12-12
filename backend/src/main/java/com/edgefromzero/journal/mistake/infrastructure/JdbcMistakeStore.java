package com.edgefromzero.journal.mistake.infrastructure;

import com.edgefromzero.journal.mistake.application.ExportedMistake;
import com.edgefromzero.journal.mistake.application.MistakeNameTakenException;
import com.edgefromzero.journal.mistake.application.MistakeStore;
import com.edgefromzero.journal.mistake.domain.Mistake;
import com.edgefromzero.journal.mistake.domain.MistakeDetails;
import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import com.edgefromzero.journal.money.domain.Decimals;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMistakeStore implements MistakeStore {

    static final String NAME_CONSTRAINT = "mistakes_user_name_uq";

    private static final String COLUMNS =
            "m.id, m.user_id, m.mistake_group, m.name, m.seed_key, m.retired, m.merged_into_id, m.created_at, m.updated_at";
    /** PLAN, EXECUTION, RISK, PSYCHOLOGY: the order of {@link MistakeGroup}. */
    private static final String GROUP_ORDER =
            "CASE m.mistake_group WHEN 'PLAN' THEN 0 WHEN 'EXECUTION' THEN 1" + " WHEN 'RISK' THEN 2 ELSE 3 END";

    private static final String ORDER = " ORDER BY " + GROUP_ORDER + ", lower(m.name), m.id";
    private static final String INSERT = "INSERT INTO journal.mistakes (id, created_at, updated_at, created_by,"
            + " updated_by, user_id, mistake_group, name, seed_key, retired, merged_into_id)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    JdbcMistakeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Counted> listOf(UUID userId, boolean includeRetired) {
        return jdbc.query(
                "SELECT " + COLUMNS + ", (SELECT count(*) FROM journal.trade_mistakes tm"
                        + " WHERE tm.mistake_id = m.id AND tm.user_id = m.user_id) AS trade_count"
                        + " FROM journal.mistakes m WHERE m.user_id = ?" + (includeRetired ? "" : " AND NOT m.retired")
                        + ORDER,
                (rs, row) -> new Counted(mistake(rs), rs.getLong("trade_count")),
                userId);
    }

    @Override
    public long count(UUID userId) {
        var count = jdbc.queryForObject("SELECT count(*) FROM journal.mistakes WHERE user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public boolean anyDefault(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.mistakes WHERE user_id = ? AND seed_key IS NOT NULL)",
                Boolean.class,
                userId));
    }

    @Override
    public int insertIfAbsent(List<Mistake> mistakes, String actor) {
        var inserted = 0;
        for (var mistake : mistakes) {
            inserted += jdbc.update(INSERT + " ON CONFLICT DO NOTHING", values(mistake, actor));
        }
        return inserted;
    }

    @Override
    public Optional<Mistake> lock(UUID userId, UUID id) {
        return lockAll(userId, List.of(id)).stream().findFirst();
    }

    @Override
    public List<Mistake> lockAll(UUID userId, Collection<UUID> ids) {
        return byIds(userId, ids, " ORDER BY m.id FOR NO KEY UPDATE");
    }

    @Override
    public List<Mistake> readShared(UUID userId, Collection<UUID> ids) {
        return byIds(userId, ids, " ORDER BY m.id FOR SHARE");
    }

    @Override
    public long tradeCount(UUID userId, UUID id) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.trade_mistakes WHERE user_id = ? AND mistake_id = ?",
                Long.class,
                userId,
                id);
        return count == null ? 0 : count;
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.mistakes WHERE user_id = ? AND lower(name) = lower(?)"
                        + " AND (?::uuid IS NULL OR id <> ?::uuid))",
                Boolean.class,
                userId,
                name,
                exceptId,
                exceptId));
    }

    @Override
    public void insert(Mistake mistake, String actor) {
        try {
            jdbc.update(INSERT, values(mistake, actor));
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public void update(Mistake mistake, String actor) {
        try {
            jdbc.update(
                    "UPDATE journal.mistakes SET mistake_group = ?, name = ?, retired = ?, merged_into_id = ?,"
                            + " updated_at = ?, updated_by = ? WHERE user_id = ? AND id = ?",
                    mistake.details().group().name(),
                    mistake.details().name(),
                    mistake.retired(),
                    mistake.mergedIntoId(),
                    Timestamp.from(mistake.updatedAt()),
                    actor,
                    mistake.userId(),
                    mistake.id());
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public int moveTradeRows(UUID userId, UUID sourceId, UUID targetId) {
        // A Trade with both: the target's row takes the summed cost (null + x = x, null + null = null, at most 100).
        var both = jdbc.update(
                "UPDATE journal.trade_mistakes t SET cost_r = CASE WHEN t.cost_r IS NULL AND s.cost_r IS NULL THEN NULL"
                        + " ELSE LEAST(100, coalesce(t.cost_r, 0) + coalesce(s.cost_r, 0)) END"
                        + " FROM journal.trade_mistakes s"
                        + " WHERE t.user_id = ? AND t.mistake_id = ? AND s.user_id = ? AND s.mistake_id = ?"
                        + " AND s.trade_id = t.trade_id",
                userId,
                targetId,
                userId,
                sourceId);
        jdbc.update(
                "DELETE FROM journal.trade_mistakes s WHERE s.user_id = ? AND s.mistake_id = ? AND EXISTS"
                        + " (SELECT 1 FROM journal.trade_mistakes t"
                        + " WHERE t.user_id = s.user_id AND t.mistake_id = ? AND t.trade_id = s.trade_id)",
                userId,
                sourceId,
                targetId);
        var moved = jdbc.update(
                "UPDATE journal.trade_mistakes SET mistake_id = ? WHERE user_id = ? AND mistake_id = ?",
                targetId,
                userId,
                sourceId);
        return both + moved;
    }

    @Override
    public List<ExportedMistake> exportOf(UUID userId) {
        var trades = new HashMap<UUID, List<ExportedMistake.OnTrade>>();
        jdbc.query(
                "SELECT mistake_id, trade_id, cost_r FROM journal.trade_mistakes WHERE user_id = ?"
                        + " ORDER BY created_at, trade_id",
                rs -> {
                    var cost = rs.getBigDecimal("cost_r");
                    trades.computeIfAbsent(rs.getObject("mistake_id", UUID.class), key -> new ArrayList<>())
                            .add(new ExportedMistake.OnTrade(
                                    rs.getObject("trade_id", UUID.class), cost == null ? null : Decimals.format(cost)));
                },
                userId);
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.mistakes m WHERE m.user_id = ?" + ORDER,
                (rs, row) -> {
                    var mistake = mistake(rs);
                    return new ExportedMistake(
                            mistake.id(),
                            mistake.details().group(),
                            mistake.details().name(),
                            mistake.isDefault(),
                            mistake.retired(),
                            mistake.mergedIntoId(),
                            mistake.createdAt(),
                            List.copyOf(trades.getOrDefault(mistake.id(), List.of())));
                },
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        jdbc.update("DELETE FROM journal.trade_mistakes WHERE user_id = ?", userId);
        return jdbc.update("DELETE FROM journal.mistakes WHERE user_id = ?", userId);
    }

    private List<Mistake> byIds(UUID userId, Collection<UUID> ids, String tail) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var distinct = List.copyOf(new LinkedHashSet<>(ids));
        var marks = String.join(", ", Collections.nCopies(distinct.size(), "?"));
        var args = new ArrayList<Object>();
        args.add(userId);
        args.addAll(distinct);
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.mistakes m WHERE m.user_id = ? AND m.id IN (" + marks + ")" + tail,
                (rs, row) -> mistake(rs),
                args.toArray());
    }

    private static Object[] values(Mistake mistake, String actor) {
        return new Object[] {
            mistake.id(),
            Timestamp.from(mistake.createdAt()),
            Timestamp.from(mistake.updatedAt()),
            actor,
            actor,
            mistake.userId(),
            mistake.details().group().name(),
            mistake.details().name(),
            mistake.seedKey(),
            mistake.retired(),
            mistake.mergedIntoId()
        };
    }

    private static RuntimeException translated(DuplicateKeyException duplicate) {
        var message = String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
        if (message.contains(NAME_CONSTRAINT)) {
            return new MistakeNameTakenException(duplicate);
        }
        return duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }

    static Mistake mistake(ResultSet rs) throws SQLException {
        return new Mistake(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                new MistakeDetails(MistakeGroup.valueOf(rs.getString("mistake_group")), rs.getString("name")),
                rs.getString("seed_key"),
                rs.getBoolean("retired"),
                rs.getObject("merged_into_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
