package com.edgefromzero.forum.activity.infrastructure;

import com.edgefromzero.forum.activity.application.ActivityItem;
import com.edgefromzero.forum.activity.application.ActivityStore;
import com.edgefromzero.forum.activity.domain.ActivityList;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@link ActivityStore} with plain SQL over {@code forum.threads}, {@code replies} and {@code reactions}. The author
 * indexes {@code threads_author_idx} and {@code replies_author_idx} serve the lists and counts, the primary key of
 * {@code reactions} (target first) the Reaction counts. A Reply counts only in a visible Thread; hidden, pending and
 * deleted posts are filtered here, never in a mapper.
 */
@Repository
class JdbcActivityStore implements ActivityStore {

    private static final String THREAD_SHOWN = "t.status = 'VISIBLE' AND t.deleted_at IS NULL";
    private static final String REPLY_SHOWN = "p.status = 'VISIBLE' AND p.deleted_at IS NULL AND " + THREAD_SHOWN;
    private static final String EXCERPT = "left(%s, " + ActivityItem.EXCERPT_LENGTH + ")";

    /** The Member's shown posts: a Thread's first post or a Reply, with its Thread's link fields. */
    private static final String POSTS =
            "SELECT 'THREAD' AS kind, t.id AS target_id, t.author_id, t.number AS thread_number,"
                    + " t.slug, t.title, NULL::int AS reply_number, " + EXCERPT.formatted("t.first_body_text")
                    + " AS excerpt,"
                    + " t.created_at FROM forum.threads t WHERE t.author_id = ANY (?) AND " + THREAD_SHOWN
                    + " UNION ALL SELECT 'REPLY', p.id, p.author_id, t.number, t.slug, t.title, p.number, "
                    + EXCERPT.formatted("p.body_text") + ", p.created_at FROM forum.replies p"
                    + " JOIN forum.threads t ON t.id = p.thread_id WHERE p.author_id = ANY (?) AND " + REPLY_SHOWN;

    private static final String REACTION_COUNT =
            "(SELECT count(*) FROM forum.reactions r WHERE r.target_type = %s AND r.target_id = %s)";

    private static final String THREADS_FROM = " FROM forum.threads t WHERE t.author_id = ? AND " + THREAD_SHOWN;
    private static final String REPLIES_FROM =
            " FROM forum.replies p JOIN forum.threads t ON t.id = p.thread_id WHERE p.author_id = ? AND " + REPLY_SHOWN;
    private static final String ACCEPTED_FROM =
            " FROM forum.replies p JOIN forum.threads t ON t.accepted_reply_id = p.id" + " WHERE p.author_id = ? AND "
                    + REPLY_SHOWN;
    private static final String REACTED_FROM = " FROM (" + POSTS.replace("= ANY (?)", "= ?") + ") posts"
            + " CROSS JOIN LATERAL " + REACTION_COUNT.formatted("posts.kind", "posts.target_id") + " AS rc (n)"
            + " WHERE rc.n > 0";

    private static final String REPLY_COLUMNS = "SELECT 'REPLY' AS kind, t.number AS thread_number, t.slug, t.title,"
            + " p.number AS reply_number, " + EXCERPT.formatted("p.body_text") + " AS excerpt, p.created_at, "
            + REACTION_COUNT.formatted("'REPLY'", "p.id") + " AS reactions";

    private final JdbcTemplate jdbc;

    JdbcActivityStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, PostCounts> countsOf(Set<UUID> authorIds) {
        var threads = new HashMap<UUID, Long>();
        var replies = new HashMap<UUID, Long>();
        var accepted = new HashMap<UUID, Long>();
        var reactions = new HashMap<UUID, Map<ReactionKind, Long>>();
        if (authorIds.isEmpty()) {
            return Map.of();
        }
        perAuthor(
                "SELECT t.author_id, count(*) AS n FROM forum.threads t WHERE t.author_id = ANY (?) AND " + THREAD_SHOWN
                        + " GROUP BY t.author_id",
                authorIds,
                1,
                (rs, id) -> threads.put(id, getLong(rs)));
        perAuthor(
                "SELECT p.author_id, count(*) AS n FROM forum.replies p JOIN forum.threads t ON t.id = p.thread_id"
                        + " WHERE p.author_id = ANY (?) AND " + REPLY_SHOWN + " GROUP BY p.author_id",
                authorIds,
                1,
                (rs, id) -> replies.put(id, getLong(rs)));
        perAuthor(
                "SELECT p.author_id, count(*) AS n FROM forum.replies p JOIN forum.threads t ON t.accepted_reply_id = p.id"
                        + " WHERE p.author_id = ANY (?) AND " + REPLY_SHOWN + " GROUP BY p.author_id",
                authorIds,
                1,
                (rs, id) -> accepted.put(id, getLong(rs)));
        perAuthor(
                "SELECT posts.author_id, r.kind, count(*) AS n FROM (" + POSTS + ") posts JOIN forum.reactions r"
                        + " ON r.target_type = posts.kind AND r.target_id = posts.target_id"
                        + " GROUP BY posts.author_id, r.kind",
                authorIds,
                2,
                (rs, id) -> {
                    var kind = ReactionKind.fromCode(rs.getString("kind"));
                    if (kind.isPresent()) {
                        reactions
                                .computeIfAbsent(id, key -> new EnumMap<>(ReactionKind.class))
                                .put(kind.get(), getLong(rs));
                    }
                });
        var result = new HashMap<UUID, PostCounts>();
        for (var id : authorIds) {
            var counts = new PostCounts(
                    threads.getOrDefault(id, 0L),
                    replies.getOrDefault(id, 0L),
                    accepted.getOrDefault(id, 0L),
                    reactions.getOrDefault(id, Map.of()));
            if (!counts.equals(PostCounts.NONE)) {
                result.put(id, counts);
            }
        }
        return result;
    }

    @Override
    public List<ActivityItem> list(UUID authorId, ActivityList list, int offset, int limit) {
        var sql =
                switch (list) {
                    case THREADS ->
                        "SELECT 'THREAD' AS kind, t.number AS thread_number, t.slug, t.title,"
                                + " NULL::int AS reply_number, " + EXCERPT.formatted("t.first_body_text")
                                + " AS excerpt,"
                                + " t.created_at, " + REACTION_COUNT.formatted("'THREAD'", "t.id") + " AS reactions"
                                + THREADS_FROM + " ORDER BY t.created_at DESC, t.number DESC";
                    case REPLIES -> REPLY_COLUMNS + REPLIES_FROM + " ORDER BY p.created_at DESC, p.id DESC";
                    case ACCEPTED -> REPLY_COLUMNS + ACCEPTED_FROM + " ORDER BY p.created_at DESC, p.id DESC";
                    case REACTED ->
                        "SELECT posts.kind, posts.thread_number, posts.slug, posts.title,"
                                + " posts.reply_number, posts.excerpt, posts.created_at, rc.n AS reactions"
                                + REACTED_FROM
                                + " ORDER BY rc.n DESC, posts.created_at DESC, posts.target_id DESC";
                };
        var args = list == ActivityList.REACTED
                ? new Object[] {authorId, authorId, limit, offset}
                : new Object[] {authorId, limit, offset};
        return jdbc.query(sql + " LIMIT ? OFFSET ?", (rs, row) -> item(rs), args);
    }

    @Override
    public long count(UUID authorId, ActivityList list) {
        var count =
                switch (list) {
                    case THREADS -> jdbc.queryForObject("SELECT count(*)" + THREADS_FROM, Long.class, authorId);
                    case REPLIES -> jdbc.queryForObject("SELECT count(*)" + REPLIES_FROM, Long.class, authorId);
                    case ACCEPTED -> jdbc.queryForObject("SELECT count(*)" + ACCEPTED_FROM, Long.class, authorId);
                    case REACTED ->
                        jdbc.queryForObject("SELECT count(*)" + REACTED_FROM, Long.class, authorId, authorId);
                };
        return count == null ? 0 : count;
    }

    private void perAuthor(String sql, Set<UUID> authorIds, int arrays, RowHandler handler) {
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(sql);
                    var ids = connection.createArrayOf("uuid", authorIds.toArray());
                    for (var i = 1; i <= arrays; i++) {
                        statement.setArray(i, ids);
                    }
                    return statement;
                },
                rs -> {
                    handler.accept(rs, rs.getObject("author_id", UUID.class));
                });
    }

    private static long getLong(ResultSet rs) throws SQLException {
        return rs.getLong("n");
    }

    private static ActivityItem item(ResultSet rs) throws SQLException {
        var replyNumber = rs.getObject("reply_number", Integer.class);
        return new ActivityItem(
                ReactionTarget.valueOf(rs.getString("kind")),
                rs.getLong("thread_number"),
                rs.getString("slug"),
                rs.getString("title"),
                replyNumber,
                rs.getString("excerpt"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getLong("reactions"));
    }

    @FunctionalInterface
    private interface RowHandler {
        void accept(ResultSet rs, UUID authorId) throws SQLException;
    }
}
