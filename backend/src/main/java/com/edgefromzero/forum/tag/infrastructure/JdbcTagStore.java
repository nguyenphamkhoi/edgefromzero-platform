package com.edgefromzero.forum.tag.infrastructure;

import com.edgefromzero.forum.tag.application.TagSlugTakenException;
import com.edgefromzero.forum.tag.application.TagStore;
import com.edgefromzero.forum.tag.application.TagView;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.tag.domain.Tag;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTagStore implements TagStore {

    static final String SLUG_CONSTRAINT = "tags_slug_uq";

    private static final String COLUMNS = "id, slug, name, created_at, updated_at";
    /** A Thread every visitor sees: the Thread list's rule. */
    private static final String VISIBLE = "t.status = 'VISIBLE' AND t.deleted_at IS NULL";

    private final JdbcTemplate jdbc;

    JdbcTagStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TagView> listWithThreadCounts() {
        return jdbc.query(
                "SELECT g.id, g.slug, g.name, count(t.id) AS thread_count FROM forum.tags g"
                        + " LEFT JOIN forum.thread_tags tt ON tt.tag_id = g.id"
                        + " LEFT JOIN forum.threads t ON t.id = tt.thread_id AND " + VISIBLE
                        + " GROUP BY g.id, g.slug, g.name ORDER BY lower(g.name), g.slug",
                (rs, row) -> new TagView(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getLong("thread_count")));
    }

    @Override
    public long threadCount(UUID tagId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.thread_tags tt JOIN forum.threads t ON t.id = tt.thread_id"
                        + " WHERE tt.tag_id = ? AND " + VISIBLE,
                Long.class,
                tagId);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Tag> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM forum.tags WHERE id = ?", (rs, row) -> tag(rs), id).stream()
                .findFirst();
    }

    @Override
    public Optional<Tag> findBySlug(String slug) {
        return jdbc.query("SELECT " + COLUMNS + " FROM forum.tags WHERE slug = ?", (rs, row) -> tag(rs), slug).stream()
                .findFirst();
    }

    @Override
    public boolean slugTaken(String slug, UUID except) {
        if (except == null) {
            return Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM forum.tags WHERE slug = ?)", Boolean.class, slug));
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM forum.tags WHERE slug = ? AND id <> ?)", Boolean.class, slug, except));
    }

    @Override
    public void insert(Tag tag, String actor) {
        try {
            jdbc.update(
                    "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                    tag.id(),
                    Timestamp.from(tag.createdAt()),
                    Timestamp.from(tag.updatedAt()),
                    actor,
                    actor,
                    tag.slug(),
                    tag.name());
        } catch (DuplicateKeyException duplicate) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
            if (message.contains(SLUG_CONSTRAINT)) {
                throw new TagSlugTakenException(duplicate);
            }
            throw duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
        }
    }

    @Override
    public boolean rename(Tag tag, String actor) {
        return jdbc.update(
                        "UPDATE forum.tags SET name = ?, updated_at = ?, updated_by = ? WHERE id = ?",
                        tag.name(),
                        Timestamp.from(tag.updatedAt()),
                        actor,
                        tag.id())
                == 1;
    }

    @Override
    public boolean delete(UUID id) {
        return jdbc.update("DELETE FROM forum.tags WHERE id = ?", id) == 1;
    }

    @Override
    public Set<UUID> lockExisting(Set<UUID> ids) {
        var found = new HashSet<UUID>();
        if (ids.isEmpty()) {
            return found;
        }
        jdbc.query(
                connection -> {
                    var statement =
                            connection.prepareStatement("SELECT id FROM forum.tags WHERE id = ANY (?) FOR KEY SHARE");
                    statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                    return statement;
                },
                rs -> {
                    found.add(rs.getObject("id", UUID.class));
                });
        return found;
    }

    @Override
    public void replaceThreadTags(UUID threadId, Set<UUID> tagIds, Instant now) {
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "DELETE FROM forum.thread_tags WHERE thread_id = ? AND NOT (tag_id = ANY (?))");
            statement.setObject(1, threadId);
            statement.setArray(2, connection.createArrayOf("uuid", tagIds.toArray()));
            return statement;
        });
        var at = Timestamp.from(now);
        for (var tagId : tagIds) {
            jdbc.update(
                    "INSERT INTO forum.thread_tags (thread_id, tag_id, created_at) VALUES (?, ?, ?)"
                            + " ON CONFLICT (thread_id, tag_id) DO NOTHING",
                    threadId,
                    tagId,
                    at);
        }
    }

    @Override
    public Map<UUID, List<ThreadTag>> tagsOf(Collection<UUID> threadIds) {
        var result = new LinkedHashMap<UUID, List<ThreadTag>>();
        if (threadIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT tt.thread_id, g.slug, g.name"
                            + " FROM forum.thread_tags tt JOIN forum.tags g ON g.id = tt.tag_id"
                            + " WHERE tt.thread_id = ANY (?) ORDER BY lower(g.name), g.slug");
                    statement.setArray(1, connection.createArrayOf("uuid", threadIds.toArray()));
                    return statement;
                },
                rs -> {
                    result.computeIfAbsent(rs.getObject("thread_id", UUID.class), id -> new ArrayList<>())
                            .add(new ThreadTag(rs.getString("slug"), rs.getString("name")));
                });
        return result;
    }

    private static Tag tag(ResultSet rs) throws SQLException {
        return new Tag(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
