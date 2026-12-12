package com.edgefromzero.content.topic.infrastructure;

import com.edgefromzero.content.facade.TopicDirectory;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@link TopicDirectory} over {@code content.topics}. */
@Component
class JdbcTopicDirectory implements TopicDirectory {

    private final JdbcTemplate jdbc;

    JdbcTopicDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TopicEntry> findBySlug(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        return jdbc
                .query(
                        "SELECT slug, name FROM content.topics WHERE slug = ?",
                        (rs, row) -> new TopicEntry(rs.getString("slug"), rs.getString("name")),
                        slug)
                .stream()
                .findFirst();
    }
}
