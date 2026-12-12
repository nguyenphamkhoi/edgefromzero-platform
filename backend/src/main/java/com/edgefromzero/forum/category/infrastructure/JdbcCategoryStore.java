package com.edgefromzero.forum.category.infrastructure;

import com.edgefromzero.forum.category.application.CategoryNotEmptyException;
import com.edgefromzero.forum.category.application.CategorySlugTakenException;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.application.LatestThread;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.category.domain.WhoCanStart;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCategoryStore implements CategoryStore {

    static final String SLUG_CONSTRAINT = "categories_slug_uq";
    /** The foreign key of {@code forum.threads} that refuses the deletion of a Category holding Threads. */
    static final String THREADS_CONSTRAINT = "threads_category_fk";

    private static final String COLUMNS = "id, slug, name, description, position, colour, who_can_start, qa_mode,"
            + " system_key, created_at, updated_at, version";

    private final JdbcTemplate jdbc;

    JdbcCategoryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Category> findAll() {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM forum.categories ORDER BY position, name, id", (rs, row) -> category(rs));
    }

    @Override
    public Optional<Category> findById(UUID id) {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM forum.categories WHERE id = ?", (rs, row) -> category(rs), id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean slugTaken(String slug) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM forum.categories WHERE slug = ?)", Boolean.class, slug));
    }

    @Override
    public Category systemCategory(SystemKey key) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM forum.categories WHERE system_key = ?",
                        (rs, row) -> category(rs),
                        key.name())
                .stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The system category " + key + " is missing"));
    }

    @Override
    public void insert(Category category, String actor) {
        var details = category.details();
        try {
            jdbc.update(
                    "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug,"
                            + " name, description, position, colour, who_can_start, qa_mode, system_key)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    category.id(),
                    Timestamp.from(category.createdAt()),
                    Timestamp.from(category.updatedAt()),
                    actor,
                    actor,
                    category.version(),
                    category.slug(),
                    details.name(),
                    details.description(),
                    details.position(),
                    details.colour(),
                    details.whoCanStart().name(),
                    details.qaMode(),
                    category.systemKey() == null ? null : category.systemKey().name());
        } catch (DuplicateKeyException duplicate) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
            if (message.contains(SLUG_CONSTRAINT)) {
                throw new CategorySlugTakenException(duplicate);
            }
            throw duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
        }
    }

    @Override
    public boolean update(Category category, long expectedVersion, String actor) {
        var details = category.details();
        return jdbc.update(
                        "UPDATE forum.categories SET name = ?, description = ?, position = ?, colour = ?,"
                                + " who_can_start = ?, qa_mode = ?, updated_at = ?, updated_by = ?,"
                                + " version = version + 1 WHERE id = ? AND version = ?",
                        details.name(),
                        details.description(),
                        details.position(),
                        details.colour(),
                        details.whoCanStart().name(),
                        details.qaMode(),
                        Timestamp.from(category.updatedAt()),
                        actor,
                        category.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public boolean delete(UUID id) {
        try {
            return jdbc.update("DELETE FROM forum.categories WHERE id = ?", id) == 1;
        } catch (DataIntegrityViolationException violation) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(violation).getMessage());
            if (message.contains(THREADS_CONSTRAINT)) {
                throw new CategoryNotEmptyException(violation);
            }
            throw violation;
        }
    }

    @Override
    public boolean hasThreads(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM forum.threads WHERE category_id = ?)", Boolean.class, id));
    }

    @Override
    public Map<UUID, Activity> activity() {
        var found = new HashMap<UUID, Activity>();
        jdbc.query(
                "SELECT DISTINCT ON (category_id) category_id, number, slug, title, last_reply_at,"
                        + " count(*) OVER (PARTITION BY category_id) AS thread_count FROM forum.threads"
                        + " WHERE status = 'VISIBLE' AND deleted_at IS NULL"
                        + " ORDER BY category_id, last_reply_at DESC, number DESC",
                rs -> {
                    var latest = new LatestThread(
                            rs.getLong("number"),
                            rs.getString("slug"),
                            rs.getString("title"),
                            rs.getTimestamp("last_reply_at").toInstant());
                    found.put(
                            rs.getObject("category_id", UUID.class), new Activity(rs.getLong("thread_count"), latest));
                });
        return found;
    }

    private static Category category(ResultSet rs) throws SQLException {
        var details = new CategoryDetails(
                rs.getString("name"),
                rs.getString("description"),
                rs.getInt("position"),
                rs.getString("colour"),
                WhoCanStart.valueOf(rs.getString("who_can_start")),
                rs.getBoolean("qa_mode"));
        var systemKey = rs.getString("system_key");
        return new Category(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                details,
                systemKey == null ? null : SystemKey.valueOf(systemKey),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }
}
