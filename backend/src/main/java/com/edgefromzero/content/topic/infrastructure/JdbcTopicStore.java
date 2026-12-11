package com.edgefromzero.content.topic.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.content.topic.domain.TopicName;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTopicStore implements TopicStore {

    private final JdbcTemplate jdbc;

    JdbcTopicStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Topic> findOrCreate(List<TopicName> names, String actor, Instant now) {
        if (names.isEmpty()) {
            return List.of();
        }
        var at = Timestamp.from(now);
        for (var name : names) {
            // ON CONFLICT: the first spelling of a slug stays its name; a concurrent creation waits and finds it.
            jdbc.update(
                    "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (slug) DO NOTHING",
                    Ids.newId(),
                    at,
                    at,
                    actor,
                    actor,
                    name.slug(),
                    name.name());
        }
        var bySlug = new HashMap<String, Topic>();
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT id, slug, name FROM content.topics WHERE slug = ANY (?)");
                    statement.setArray(
                            1,
                            connection.createArrayOf(
                                    "varchar",
                                    names.stream().map(TopicName::slug).toArray()));
                    return statement;
                },
                rs -> {
                    var topic = new Topic(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"));
                    bySlug.put(topic.slug(), topic);
                });
        return names.stream().map(name -> bySlug.get(name.slug())).toList();
    }

    @Override
    public Map<UUID, List<Topic>> topicsOf(Collection<UUID> postIds) {
        var result = new LinkedHashMap<UUID, List<Topic>>();
        if (postIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT pt.post_id, t.id, t.slug, t.name"
                            + " FROM content.post_topics pt JOIN content.topics t ON t.id = pt.topic_id"
                            + " WHERE pt.post_id = ANY (?) ORDER BY lower(t.name), t.slug");
                    statement.setArray(1, connection.createArrayOf("uuid", postIds.toArray()));
                    return statement;
                },
                rs -> {
                    result.computeIfAbsent(rs.getObject("post_id", UUID.class), id -> new ArrayList<>())
                            .add(new Topic(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name")));
                });
        return result;
    }

    @Override
    public void replaceForPost(UUID postId, Collection<UUID> topicIds, Instant now) {
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "DELETE FROM content.post_topics WHERE post_id = ? AND NOT (topic_id = ANY (?))");
            statement.setObject(1, postId);
            statement.setArray(2, connection.createArrayOf("uuid", topicIds.toArray()));
            return statement;
        });
        var at = Timestamp.from(now);
        for (var topicId : topicIds) {
            jdbc.update(
                    "INSERT INTO content.post_topics (post_id, topic_id, created_at) VALUES (?, ?, ?)"
                            + " ON CONFLICT (post_id, topic_id) DO NOTHING",
                    postId,
                    topicId,
                    at);
        }
    }

    @Override
    public Optional<Topic> findBySlug(String slug) {
        return jdbc
                .query(
                        "SELECT id, slug, name FROM content.topics WHERE slug = ?",
                        (rs, row) ->
                                new Topic(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name")),
                        slug)
                .stream()
                .findFirst();
    }
}
