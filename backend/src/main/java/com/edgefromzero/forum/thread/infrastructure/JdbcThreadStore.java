package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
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
class JdbcThreadStore implements ThreadStore {

    static final String COLUMNS = "t.id, t.number, t.slug, t.category_id, t.author_id, t.title, t.first_body_html,"
            + " t.first_body_text, t.status, t.pinned, t.locked, t.accepted_reply_id, t.reply_count, t.last_reply_at,"
            + " t.view_count, t.post_id, t.created_at, t.updated_at, t.edited_at, t.version";
    static final String VISIBLE = "t.status = 'VISIBLE' AND t.deleted_at IS NULL";

    private final JdbcTemplate jdbc;

    JdbcThreadStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long nextNumber() {
        var number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        if (number == null) {
            throw new IllegalStateException("forum.thread_number_seq answered no value");
        }
        return number;
    }

    @Override
    public void insert(Thread thread, String actor) {
        insert(thread, actor, "");
    }

    @Override
    public boolean insertDiscussion(Thread thread, String actor) {
        return insert(thread, actor, " ON CONFLICT (post_id) WHERE post_id IS NOT NULL DO NOTHING") == 1;
    }

    private int insert(Thread thread, String actor, String onConflict) {
        var content = thread.content();
        var activity = thread.activity();
        return jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, pinned, locked,"
                        + " accepted_reply_id, reply_count, last_reply_at, view_count, post_id, edited_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)" + onConflict,
                thread.id(),
                Timestamp.from(thread.createdAt()),
                Timestamp.from(thread.updatedAt()),
                actor,
                actor,
                thread.version(),
                thread.number(),
                thread.slug(),
                thread.categoryId(),
                thread.authorId(),
                content.title(),
                content.bodyHtml(),
                content.bodyText(),
                activity.status().name(),
                activity.pinned().name(),
                activity.locked(),
                thread.acceptedReplyId(),
                activity.replyCount(),
                Timestamp.from(activity.lastReplyAt()),
                activity.viewCount(),
                activity.postId(),
                timestamp(thread.editedAt()));
    }

    @Override
    public boolean update(Thread thread, long expectedVersion, String actor) {
        var content = thread.content();
        return jdbc.update(
                        "UPDATE forum.threads SET title = ?, slug = ?, first_body_html = ?, first_body_text = ?,"
                                + " edited_at = ?, updated_at = ?, updated_by = ?, version = version + 1"
                                + " WHERE id = ? AND version = ? AND deleted_at IS NULL",
                        content.title(),
                        thread.slug(),
                        content.bodyHtml(),
                        content.bodyText(),
                        timestamp(thread.editedAt()),
                        Timestamp.from(thread.updatedAt()),
                        actor,
                        thread.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public Optional<Thread> findByNumber(long number) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM forum.threads t WHERE t.number = ? AND t.deleted_at IS NULL",
                        (rs, row) -> thread(rs),
                        number)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Thread> findVisibleByNumber(long number) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM forum.threads t WHERE t.number = ? AND " + VISIBLE,
                        (rs, row) -> thread(rs),
                        number)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Thread> lockVisibleByNumber(long number) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM forum.threads t WHERE t.number = ? AND " + VISIBLE + " FOR UPDATE",
                        (rs, row) -> thread(rs),
                        number)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Thread> lockById(UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS
                                + " FROM forum.threads t WHERE t.id = ? AND t.deleted_at IS NULL FOR UPDATE",
                        (rs, row) -> thread(rs),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Thread> lockByPostId(UUID postId) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS
                                + " FROM forum.threads t WHERE t.post_id = ? AND t.deleted_at IS NULL FOR UPDATE",
                        (rs, row) -> thread(rs),
                        postId)
                .stream()
                .findFirst();
    }

    @Override
    public void updateModeration(Thread thread, String actor) {
        var activity = thread.activity();
        jdbc.update(
                "UPDATE forum.threads SET status = ?, pinned = ?, locked = ?, category_id = ?, updated_at = ?,"
                        + " updated_by = ? WHERE id = ?",
                activity.status().name(),
                activity.pinned().name(),
                activity.locked(),
                thread.categoryId(),
                Timestamp.from(thread.updatedAt()),
                actor,
                thread.id());
    }

    @Override
    public boolean markDeleted(UUID id, Instant at, String actor) {
        return jdbc.update(
                        "UPDATE forum.threads SET deleted_at = ?, updated_at = ?, updated_by = ? WHERE id = ?"
                                + " AND deleted_at IS NULL",
                        Timestamp.from(at),
                        Timestamp.from(at),
                        actor,
                        id)
                == 1;
    }

    @Override
    public void updateReplies(Thread thread) {
        var activity = thread.activity();
        jdbc.update(
                "UPDATE forum.threads SET reply_count = ?, last_reply_at = ?, accepted_reply_id = ? WHERE id = ?",
                activity.replyCount(),
                Timestamp.from(activity.lastReplyAt()),
                thread.acceptedReplyId(),
                thread.id());
    }

    @Override
    public List<Thread> listVisible(ListFilter filter, int page, int size) {
        var args = new ArrayList<Object>();
        var with = "";
        var from = " FROM forum.threads t JOIN forum.categories c ON c.id = t.category_id";
        var order = " ORDER BY " + pinOrder(filter) + "t.last_reply_at DESC, t.number DESC";
        if (filter.top() != null) {
            with = top(filter.top(), args);
            from += " LEFT JOIN top_reactions s ON s.thread_id = t.id";
            order = " ORDER BY coalesce(s.reactions, 0) DESC, t.last_reply_at DESC, t.number DESC";
        }
        var where = where(filter, args);
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                with + "SELECT " + COLUMNS + from + where + order + " LIMIT ? OFFSET ?",
                (rs, row) -> thread(rs),
                args.toArray());
    }

    /**
     * FRM-06: the Reactions per Thread received in the period, on the first post and on Replies neither deleted nor hidden;
     * the {@code created_at} bound uses {@code reactions_created_idx}.
     */
    private static String top(TopReactions top, List<Object> args) {
        var since = "";
        if (top.since() != null) {
            since = " AND r.created_at >= ?";
            args.add(Timestamp.from(top.since()));
            args.add(Timestamp.from(top.since()));
        }
        return "WITH top_reactions AS (SELECT x.thread_id, count(*) AS reactions FROM ("
                + "SELECT r.target_id AS thread_id FROM forum.reactions r WHERE r.target_type = 'THREAD'" + since
                + " UNION ALL SELECT p.thread_id FROM forum.reactions r JOIN forum.replies p ON p.id = r.target_id"
                + " WHERE r.target_type = 'REPLY' AND p.deleted_at IS NULL AND p.status = 'VISIBLE'" + since
                + ") x GROUP BY x.thread_id) ";
    }

    @Override
    public long countVisible(ListFilter filter) {
        var args = new ArrayList<Object>();
        var where = where(filter, args);
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.threads t JOIN forum.categories c ON c.id = t.category_id" + where,
                Long.class,
                args.toArray());
        return count == null ? 0 : count;
    }

    /**
     * FRM-08: pinning orders the {@code latest} list only (not {@code unanswered} or {@code top}); {@code GLOBAL} Threads
     * lead every list, a Category's own list then shows its {@code CATEGORY} Threads.
     */
    private static String pinOrder(ListFilter filter) {
        if (filter.unanswered() || filter.top() != null) {
            return "";
        }
        if (filter.categoryId() == null) {
            return "CASE WHEN t.pinned = 'GLOBAL' THEN 0 ELSE 1 END, ";
        }
        return "CASE t.pinned WHEN 'GLOBAL' THEN 0 WHEN 'CATEGORY' THEN 1 ELSE 2 END, ";
    }

    private static String where(ListFilter filter, List<Object> args) {
        var where = new StringBuilder(" WHERE ").append(VISIBLE);
        if (filter.categoryId() != null) {
            where.append(" AND t.category_id = ?");
            args.add(filter.categoryId());
        }
        if (filter.tagId() != null) {
            where.append(
                    " AND EXISTS (SELECT 1 FROM forum.thread_tags tt WHERE tt.thread_id = t.id AND tt.tag_id = ?)");
            args.add(filter.tagId());
        }
        if (filter.unanswered()) {
            where.append(" AND (t.reply_count = 0 OR (c.qa_mode AND t.accepted_reply_id IS NULL))");
        }
        return where.toString();
    }

    @Override
    public boolean addView(long number) {
        return jdbc.update(
                        "UPDATE forum.threads t SET view_count = view_count + 1 WHERE t.number = ? AND " + VISIBLE,
                        number)
                == 1;
    }

    @Override
    public List<ExportedThread> authoredBy(UUID authorId) {
        return jdbc.query(
                "SELECT t.number, t.title, c.slug AS category, t.first_body_text, t.created_at FROM forum.threads t"
                        + " JOIN forum.categories c ON c.id = t.category_id WHERE t.author_id = ?"
                        + " ORDER BY t.created_at, t.number",
                (rs, row) -> new ExportedThread(
                        rs.getLong("number"),
                        rs.getString("title"),
                        rs.getString("category"),
                        rs.getString("first_body_text"),
                        rs.getTimestamp("created_at").toInstant()),
                authorId);
    }

    static Thread thread(ResultSet rs) throws SQLException {
        var content = new ThreadContent(
                rs.getString("title"), rs.getString("first_body_html"), rs.getString("first_body_text"));
        var activity = new Thread.Activity(
                ThreadStatus.valueOf(rs.getString("status")),
                Pinned.valueOf(rs.getString("pinned")),
                rs.getBoolean("locked"),
                rs.getInt("reply_count"),
                rs.getTimestamp("last_reply_at").toInstant(),
                rs.getLong("view_count"),
                rs.getObject("post_id", UUID.class));
        return new Thread(
                rs.getObject("id", UUID.class),
                rs.getLong("number"),
                rs.getString("slug"),
                rs.getObject("category_id", UUID.class),
                rs.getObject("author_id", UUID.class),
                content,
                activity,
                rs.getObject("accepted_reply_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                instant(rs.getTimestamp("edited_at")),
                rs.getLong("version"));
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
