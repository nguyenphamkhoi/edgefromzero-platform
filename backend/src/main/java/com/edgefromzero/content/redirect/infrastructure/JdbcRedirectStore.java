package com.edgefromzero.content.redirect.infrastructure;

import com.edgefromzero.content.redirect.application.RedirectStore;
import com.edgefromzero.content.redirect.domain.Redirect;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRedirectStore implements RedirectStore {

    static final String FROM_CONSTRAINT = "redirects_from_uq";

    private static final String COLUMNS = "id, from_path, to_path, hits, last_hit_at, created_at, updated_at";
    /** The Slug of a Redirect's target path {@code /posts/<slug>/}: the third part between slashes. */
    private static final String TARGET_IS_PUBLISHED = "EXISTS (SELECT 1 FROM content.posts p"
            + " WHERE p.slug = split_part(r.to_path, '/', 3) AND p.status = 'PUBLISHED')";

    private final JdbcTemplate jdbc;

    JdbcRedirectStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Redirect> findById(UUID id) {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM content.redirects WHERE id = ?", (rs, row) -> redirect(rs), id)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Redirect> findBySource(RedirectPath from) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM content.redirects WHERE from_path = ?",
                        (rs, row) -> redirect(rs),
                        from.value())
                .stream()
                .findFirst();
    }

    @Override
    public boolean postHolds(String slug) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM content.posts WHERE slug = ?)", Boolean.class, slug));
    }

    @Override
    public void insert(Redirect redirect, String actor) {
        jdbc.update(
                "INSERT INTO content.redirects (id, created_at, updated_at, created_by, updated_by, from_path, to_path,"
                        + " status_code, hits, last_hit_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                redirect.id(),
                Timestamp.from(redirect.createdAt()),
                Timestamp.from(redirect.updatedAt()),
                actor,
                actor,
                redirect.from().value(),
                redirect.to().value(),
                redirect.statusCode(),
                redirect.hits(),
                timestamp(redirect.lastHitAt()));
    }

    @Override
    public boolean updateTarget(Redirect redirect, String actor) {
        return jdbc.update(
                        "UPDATE content.redirects SET to_path = ?, updated_at = ?, updated_by = ? WHERE id = ?",
                        redirect.to().value(),
                        Timestamp.from(redirect.updatedAt()),
                        actor,
                        redirect.id())
                == 1;
    }

    @Override
    public int retargetAll(RedirectPath oldTarget, RedirectPath newTarget, String actor, Instant now) {
        return jdbc.update(
                "UPDATE content.redirects SET to_path = ?, updated_at = ?, updated_by = ? WHERE to_path = ?",
                newTarget.value(),
                Timestamp.from(now),
                actor,
                oldTarget.value());
    }

    @Override
    public boolean delete(UUID id) {
        return jdbc.update("DELETE FROM content.redirects WHERE id = ?", id) == 1;
    }

    @Override
    public List<Redirect> search(String contains, int page, int size) {
        var args = new ArrayList<Object>();
        var sql = "SELECT " + COLUMNS + " FROM content.redirects" + where(contains, args)
                + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(sql, (rs, row) -> redirect(rs), args.toArray());
    }

    @Override
    public long count(String contains) {
        var args = new ArrayList<Object>();
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM content.redirects" + where(contains, args), Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public Optional<RedirectPath> hitPublished(RedirectPath from, Instant now) {
        return jdbc
                .queryForList(
                        "UPDATE content.redirects r SET hits = r.hits + 1, last_hit_at = ? WHERE r.from_path = ? AND "
                                + TARGET_IS_PUBLISHED + " RETURNING r.to_path",
                        String.class,
                        Timestamp.from(now),
                        from.value())
                .stream()
                .findFirst()
                .map(RedirectPath::new);
    }

    private static String where(String contains, List<Object> args) {
        if (contains == null) {
            return "";
        }
        var pattern = "%" + escapeLike(contains) + "%";
        args.add(pattern);
        args.add(pattern);
        return " WHERE from_path ILIKE ? ESCAPE '\\' OR to_path ILIKE ? ESCAPE '\\'";
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Redirect redirect(ResultSet rs) throws SQLException {
        return new Redirect(
                rs.getObject("id", UUID.class),
                new RedirectPath(rs.getString("from_path")),
                new RedirectPath(rs.getString("to_path")),
                rs.getLong("hits"),
                instant(rs, "last_hit_at"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
