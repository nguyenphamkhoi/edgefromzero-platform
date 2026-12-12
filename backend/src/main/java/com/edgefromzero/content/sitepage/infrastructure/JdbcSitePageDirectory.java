package com.edgefromzero.content.sitepage.infrastructure;

import com.edgefromzero.content.facade.SitePageDirectory;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@link SitePageDirectory} over {@code content.site_pages}. */
@Component
class JdbcSitePageDirectory implements SitePageDirectory {

    private final JdbcTemplate jdbc;

    JdbcSitePageDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> findTitle(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        return jdbc.queryForList("SELECT title FROM content.site_pages WHERE slug = ?", String.class, slug).stream()
                .findFirst();
    }
}
