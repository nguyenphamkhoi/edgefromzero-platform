package com.edgefromzero.content.preview.infrastructure;

import com.edgefromzero.content.preview.application.PreviewTokenStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPreviewTokenStore implements PreviewTokenStore {

    private final JdbcTemplate jdbc;

    JdbcPreviewTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean lockPost(UUID postId) {
        return !jdbc.queryForList("SELECT id FROM content.posts WHERE id = ? FOR UPDATE", UUID.class, postId)
                .isEmpty();
    }

    @Override
    public void replace(UUID postId, String tokenHash, int revisionNumber, Instant expiresAt, Instant createdAt) {
        jdbc.update("DELETE FROM content.preview_tokens WHERE post_id = ?", postId);
        jdbc.update(
                "INSERT INTO content.preview_tokens (token_hash, post_id, revision_number, expires_at, created_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                tokenHash,
                postId,
                revisionNumber,
                Timestamp.from(expiresAt),
                Timestamp.from(createdAt));
    }

    @Override
    public Optional<Pin> findValid(String tokenHash, Instant now) {
        return jdbc
                .query(
                        "SELECT post_id, revision_number, expires_at FROM content.preview_tokens"
                                + " WHERE token_hash = ? AND expires_at > ?",
                        (rs, row) -> new Pin(
                                rs.getObject("post_id", UUID.class),
                                rs.getInt("revision_number"),
                                rs.getTimestamp("expires_at").toInstant()),
                        tokenHash,
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }
}
