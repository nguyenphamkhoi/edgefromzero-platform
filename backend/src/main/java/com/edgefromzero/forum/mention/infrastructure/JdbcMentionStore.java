package com.edgefromzero.forum.mention.infrastructure;

import com.edgefromzero.forum.mention.application.MentionStore;
import com.edgefromzero.forum.mention.domain.MentionTarget;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link MentionStore} with plain SQL; a post holds at most ten rows, so each change is one statement per row. */
@Repository
class JdbcMentionStore implements MentionStore {

    private final JdbcTemplate jdbc;

    JdbcMentionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<UUID> mentionedIn(MentionTarget type, UUID targetId) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT mentioned_user_id FROM forum.mentions WHERE target_type = ? AND target_id = ?",
                UUID.class,
                type.name(),
                targetId));
    }

    @Override
    public void insert(MentionTarget type, UUID targetId, Collection<UUID> userIds, Instant now) {
        var at = Timestamp.from(now);
        for (var userId : userIds) {
            jdbc.update(
                    "INSERT INTO forum.mentions (target_type, target_id, mentioned_user_id, created_at)"
                            + " VALUES (?, ?, ?, ?) ON CONFLICT ON CONSTRAINT mentions_pk DO NOTHING",
                    type.name(),
                    targetId,
                    userId,
                    at);
        }
    }

    @Override
    public void delete(MentionTarget type, UUID targetId, Collection<UUID> userIds) {
        for (var userId : userIds) {
            jdbc.update(
                    "DELETE FROM forum.mentions WHERE target_type = ? AND target_id = ? AND mentioned_user_id = ?",
                    type.name(),
                    targetId,
                    userId);
        }
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM forum.mentions WHERE mentioned_user_id = ?", userId);
    }
}
