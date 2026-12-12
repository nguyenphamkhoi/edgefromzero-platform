package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.post.application.PostImageStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPostImageStore implements PostImageStore {

    private static final String COLUMNS = "id, file_key, alt, width, height, bytes, post_id, created_at, created_by";

    /** The image's public URL, as a body's {@code <img src>} holds it: {@code /media/} and the key without {@code public/}. */
    private static final String URL_OF_I = "'/media/' || substr(i.file_key, 8)";

    private final JdbcTemplate jdbc;

    JdbcPostImageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(PostImage image) {
        var at = Timestamp.from(image.createdAt());
        jdbc.update(
                "INSERT INTO content.post_images (id, created_at, updated_at, created_by, updated_by, post_id, file_key,"
                        + " alt, width, height, bytes) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                image.id(),
                at,
                at,
                image.createdBy(),
                image.createdBy(),
                image.postId(),
                image.fileKey(),
                image.alt(),
                image.width(),
                image.height(),
                image.bytes());
    }

    @Override
    public long used(UUID userId, String module) {
        if (!ContentModuleConfig.SCHEMA.equals(module)) {
            return 0;
        }
        var used = jdbc.queryForObject(
                "SELECT coalesce(sum(bytes), 0) FROM content.post_images WHERE created_by = ?",
                Long.class,
                userId.toString());
        return used == null ? 0 : used;
    }

    @Override
    public boolean exists(String fileKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.post_images WHERE file_key = ?)", Boolean.class, fileKey));
    }

    @Override
    public int attach(UUID postId, Collection<String> fileKeys, String actor, Instant at) {
        return jdbc.update(connection -> {
            var statement = connection.prepareStatement("UPDATE content.post_images SET post_id = ?, updated_at = ?,"
                    + " updated_by = ? WHERE post_id IS NULL AND file_key = ANY (?)");
            statement.setObject(1, postId);
            statement.setTimestamp(2, Timestamp.from(at));
            statement.setString(3, actor);
            statement.setArray(4, connection.createArrayOf("varchar", fileKeys.toArray()));
            return statement;
        });
    }

    @Override
    public List<PostImage> recent(UUID uploader, UUID postId, int limit) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM content.post_images WHERE created_by = ? OR post_id = ?"
                        + " ORDER BY created_at DESC, id DESC LIMIT ?",
                (rs, row) -> image(rs),
                uploader.toString(),
                postId,
                limit);
    }

    @Override
    public List<Orphan> lockOrphans(Instant before, int limit) {
        // A reference is the Cover key or the URL inside a body; strpos keeps the URL a literal (no LIKE wildcards).
        return jdbc.query(
                "SELECT i.id, i.file_key FROM content.post_images i WHERE i.created_at < ?"
                        + " AND NOT EXISTS (SELECT 1 FROM content.posts p WHERE p.cover_key = i.file_key)"
                        + " AND NOT EXISTS (SELECT 1 FROM content.posts p WHERE strpos(p.body_html, " + URL_OF_I
                        + ") > 0)"
                        + " AND NOT EXISTS (SELECT 1 FROM content.post_revisions r WHERE strpos(r.body_html, "
                        + URL_OF_I + ") > 0)"
                        + " AND NOT EXISTS (SELECT 1 FROM content.site_pages s WHERE strpos(s.body_html, " + URL_OF_I
                        + ") > 0)"
                        + " ORDER BY i.created_at, i.id LIMIT ? FOR UPDATE OF i SKIP LOCKED",
                (rs, row) -> new Orphan(rs.getObject("id", UUID.class), rs.getString("file_key")),
                Timestamp.from(before),
                limit);
    }

    @Override
    public void delete(Collection<UUID> ids) {
        if (!ids.isEmpty()) {
            jdbc.update(connection -> {
                var statement = connection.prepareStatement("DELETE FROM content.post_images WHERE id = ANY (?)");
                statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                return statement;
            });
        }
    }

    @Override
    public List<PostImage> uploadedBy(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM content.post_images WHERE created_by = ? ORDER BY created_at, id",
                (rs, row) -> image(rs),
                userId.toString());
    }

    private static PostImage image(ResultSet rs) throws SQLException {
        return new PostImage(
                rs.getObject("id", UUID.class),
                rs.getString("file_key"),
                rs.getString("alt"),
                rs.getInt("width"),
                rs.getInt("height"),
                rs.getLong("bytes"),
                rs.getObject("post_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("created_by"));
    }
}
