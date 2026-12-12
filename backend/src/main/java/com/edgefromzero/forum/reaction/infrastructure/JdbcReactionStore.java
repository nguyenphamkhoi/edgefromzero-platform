package com.edgefromzero.forum.reaction.infrastructure;

import com.edgefromzero.forum.reaction.application.ReactionStore;
import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReactionStore implements ReactionStore {

    private final JdbcTemplate jdbc;

    JdbcReactionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean delete(Reaction reaction) {
        return jdbc.update(
                        "DELETE FROM forum.reactions WHERE target_type = ? AND target_id = ? AND user_id = ? AND kind = ?",
                        reaction.targetType().name(),
                        reaction.targetId(),
                        reaction.userId(),
                        reaction.kind().code())
                == 1;
    }

    @Override
    public void insert(Reaction reaction, Instant at) {
        jdbc.update(
                "INSERT INTO forum.reactions (target_type, target_id, user_id, kind, created_at) VALUES (?, ?, ?, ?, ?)"
                        + " ON CONFLICT ON CONSTRAINT reactions_pkey DO NOTHING",
                reaction.targetType().name(),
                reaction.targetId(),
                reaction.userId(),
                reaction.kind().code(),
                Timestamp.from(at));
    }

    @Override
    public Map<UUID, Map<ReactionKind, Integer>> countsOf(ReactionTarget targetType, Collection<UUID> targetIds) {
        var counts = new HashMap<UUID, Map<ReactionKind, Integer>>();
        if (targetIds.isEmpty()) {
            return counts;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT r.target_id, r.kind, count(*) AS n FROM forum.reactions r WHERE r.target_type = ?"
                                    + " AND r.target_id = ANY (?) GROUP BY r.target_id, r.kind");
                    statement.setString(1, targetType.name());
                    statement.setArray(2, connection.createArrayOf("uuid", targetIds.toArray()));
                    return statement;
                },
                rs -> {
                    counts.computeIfAbsent(
                                    rs.getObject("target_id", UUID.class), id -> new EnumMap<>(ReactionKind.class))
                            .put(kind(rs.getString("kind")), rs.getInt("n"));
                });
        return counts;
    }

    @Override
    public Map<UUID, Set<ReactionKind>> kindsOf(ReactionTarget targetType, Collection<UUID> targetIds, UUID userId) {
        var kinds = new HashMap<UUID, Set<ReactionKind>>();
        if (targetIds.isEmpty()) {
            return kinds;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT r.target_id, r.kind FROM forum.reactions r WHERE r.target_type = ?"
                                    + " AND r.target_id = ANY (?) AND r.user_id = ?");
                    statement.setString(1, targetType.name());
                    statement.setArray(2, connection.createArrayOf("uuid", targetIds.toArray()));
                    statement.setObject(3, userId);
                    return statement;
                },
                rs -> {
                    kinds.computeIfAbsent(
                                    rs.getObject("target_id", UUID.class), id -> EnumSet.noneOf(ReactionKind.class))
                            .add(kind(rs.getString("kind")));
                });
        return kinds;
    }

    @Override
    public List<ExportedReaction> reactedBy(UUID userId) {
        return jdbc.query(
                "SELECT x.target_type, x.thread_number, x.reply_number, x.kind, x.created_at FROM ("
                        + " SELECT r.target_type, t.number AS thread_number, NULL::INT AS reply_number, r.kind,"
                        + " r.created_at FROM forum.reactions r JOIN forum.threads t ON t.id = r.target_id"
                        + " WHERE r.target_type = 'THREAD' AND r.user_id = ?"
                        + " UNION ALL"
                        + " SELECT r.target_type, t.number, p.number, r.kind, r.created_at FROM forum.reactions r"
                        + " JOIN forum.replies p ON p.id = r.target_id JOIN forum.threads t ON t.id = p.thread_id"
                        + " WHERE r.target_type = 'REPLY' AND r.user_id = ?"
                        + ") x ORDER BY x.created_at, x.thread_number, x.reply_number NULLS FIRST, x.kind",
                (rs, row) -> new ExportedReaction(
                        ReactionTarget.valueOf(rs.getString("target_type")),
                        rs.getLong("thread_number"),
                        rs.getObject("reply_number", Integer.class),
                        rs.getString("kind"),
                        rs.getTimestamp("created_at").toInstant()),
                userId,
                userId);
    }

    private static ReactionKind kind(String code) {
        return ReactionKind.fromCode(code)
                .orElseThrow(() -> new IllegalStateException("Unknown reaction kind in forum.reactions: " + code));
    }
}
