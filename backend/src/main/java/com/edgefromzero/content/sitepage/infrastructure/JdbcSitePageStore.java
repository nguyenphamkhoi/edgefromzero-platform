package com.edgefromzero.content.sitepage.infrastructure;

import com.edgefromzero.content.sitepage.application.SitePageStore;
import com.edgefromzero.content.sitepage.domain.SitePage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSitePageStore implements SitePageStore {

    private static final String COLUMNS = "id, slug, title, body_html, version, updated_at";

    private final JdbcTemplate jdbc;

    JdbcSitePageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SitePage> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM content.site_pages", JdbcSitePageStore::map).stream()
                .sorted(Comparator.comparingInt(page -> SitePage.SLUGS.indexOf(page.slug())))
                .toList();
    }

    @Override
    public Optional<SitePage> findBySlug(String slug) {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM content.site_pages WHERE slug = ?", JdbcSitePageStore::map, slug)
                .stream()
                .findFirst();
    }

    @Override
    public boolean update(SitePage page, String actor) {
        return jdbc.update(
                        "UPDATE content.site_pages SET title = ?, body_html = ?, updated_at = ?, updated_by = ?,"
                                + " version = version + 1 WHERE id = ? AND version = ?",
                        page.title(),
                        page.bodyHtml(),
                        Timestamp.from(page.updatedAt()),
                        actor,
                        page.id(),
                        page.version())
                == 1;
    }

    private static SitePage map(ResultSet rs, int row) throws SQLException {
        return new SitePage(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("title"),
                rs.getString("body_html"),
                rs.getLong("version"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
