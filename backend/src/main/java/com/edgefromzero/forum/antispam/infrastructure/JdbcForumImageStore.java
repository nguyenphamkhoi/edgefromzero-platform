package com.edgefromzero.forum.antispam.infrastructure;

import com.edgefromzero.forum.antispam.application.ForumImageStore;
import com.edgefromzero.forum.antispam.application.PostingStore.Counted;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcForumImageStore implements ForumImageStore {

    private final JdbcTemplate jdbc;

    JdbcForumImageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(ForumImage image) {
        var at = Timestamp.from(image.createdAt());
        var actor = image.userId().toString();
        jdbc.update(
                "INSERT INTO forum.images (id, created_at, updated_at, created_by, updated_by, user_id, file_key, bytes,"
                        + " width, height) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                image.id(),
                at,
                at,
                actor,
                actor,
                image.userId(),
                image.fileKey(),
                image.bytes(),
                image.width(),
                image.height());
    }

    @Override
    public long usedBytes(UUID userId) {
        var used = jdbc.queryForObject(
                "SELECT coalesce(sum(bytes), 0) FROM forum.images WHERE user_id = ?", Long.class, userId);
        return used == null ? 0 : used;
    }

    @Override
    public Counted uploadedSince(UUID userId, Instant since) {
        return jdbc.queryForObject(
                "SELECT count(*) AS uploaded, min(created_at) AS oldest FROM forum.images WHERE user_id = ?"
                        + " AND created_at >= ?",
                (rs, row) -> {
                    var oldest = rs.getTimestamp("oldest");
                    return new Counted(rs.getLong("uploaded"), oldest == null ? null : oldest.toInstant());
                },
                userId,
                Timestamp.from(since));
    }

    @Override
    public Set<String> ownedBy(UUID userId, Set<String> keys) {
        if (keys.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.queryForList(
                "SELECT file_key FROM forum.images WHERE user_id = ? AND file_key = ANY (?)",
                String.class,
                userId,
                keys.toArray(String[]::new)));
    }

    @Override
    public List<ExportedImage> uploadedBy(UUID userId) {
        return jdbc.query(
                "SELECT file_key, bytes, width, height, created_at FROM forum.images WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                (rs, row) -> new ExportedImage(
                        "/media/" + rs.getString("file_key").substring("public/".length()),
                        rs.getLong("bytes"),
                        rs.getInt("width"),
                        rs.getInt("height"),
                        rs.getTimestamp("created_at").toInstant()),
                userId);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM forum.images WHERE user_id = ?", userId);
    }
}
