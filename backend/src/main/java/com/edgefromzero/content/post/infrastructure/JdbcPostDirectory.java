package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@link PostDirectory} over {@code content.posts}; every query filters {@code status = 'PUBLISHED'}. */
@Component
class JdbcPostDirectory implements PostDirectory {

    private static final String COLUMNS = "id, slug, title, excerpt, kind, error_text, cover_key, cover_alt, author_id,"
            + " published_at, updated_content_at";

    private final JdbcTemplate jdbc;

    JdbcPostDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, PublishedPost> findPublishedByIds(Collection<UUID> ids) {
        var found = new LinkedHashMap<UUID, PublishedPost>();
        if (ids == null || ids.isEmpty()) {
            return found;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT " + COLUMNS + " FROM content.posts WHERE status = 'PUBLISHED' AND id = ANY (?)");
                    statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                    return statement;
                },
                rs -> {
                    var post = post(rs);
                    found.put(post.id(), post);
                });
        return found;
    }

    @Override
    public Optional<PublishedPost> findPublishedBySlug(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM content.posts WHERE status = 'PUBLISHED' AND slug = ?",
                        (rs, row) -> post(rs),
                        slug)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<String> resolveRedirect(String path) {
        return RedirectPath.tryParse(path)
                .flatMap(from -> jdbc
                        .queryForList(
                                "SELECT r.to_path FROM content.redirects r WHERE r.from_path = ? AND EXISTS (SELECT 1 FROM"
                                        + " content.posts p WHERE p.slug = split_part(r.to_path, '/', 3)"
                                        + " AND p.status = 'PUBLISHED')",
                                String.class,
                                from.value())
                        .stream()
                        .findFirst());
    }

    private static PublishedPost post(ResultSet rs) throws SQLException {
        var updated = rs.getTimestamp("updated_content_at");
        return new PublishedPost(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("title"),
                rs.getString("excerpt"),
                rs.getString("kind"),
                rs.getString("error_text"),
                rs.getString("cover_key"),
                rs.getString("cover_alt"),
                rs.getObject("author_id", UUID.class),
                published(rs.getTimestamp("published_at")).toInstant(),
                updated == null ? null : updated.toInstant());
    }

    private static Timestamp published(Timestamp value) {
        if (value == null) {
            throw new IllegalStateException("A published post has no published_at");
        }
        return value;
    }
}
