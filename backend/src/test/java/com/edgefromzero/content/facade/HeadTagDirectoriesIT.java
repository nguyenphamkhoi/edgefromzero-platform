package com.edgefromzero.content.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.content.facade.SeriesDirectory.PublishedSeries;
import com.edgefromzero.content.facade.TopicDirectory.TopicEntry;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * MIG-03 against PostgreSQL (skipped without Docker): {@link SeriesDirectory}, {@link TopicDirectory} and
 * {@link SitePageDirectory}, the reads behind the head tags of ADR 0034. Rows carry this test's own Slug suffix.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class HeadTagDirectoriesIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private SeriesDirectory series;

    @Autowired
    private TopicDirectory topics;

    @Autowired
    private SitePageDirectory sitePages;

    @Autowired
    private JdbcTemplate jdbc;

    private String tag;
    private Timestamp now;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        now = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    private UUID post(String name, String status) {
        var id = UUID.randomUUID();
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at,"
                        + " slug_frozen, scheduled_at) VALUES (?, ?, ?, 'it', 'it', 1, ?, 'Lesson', ?, 'article',"
                        + " '<p>b</p>', 'b', ?, ?, ?, ?, ?)",
                id,
                now,
                now,
                name + "-" + tag,
                EXCERPT,
                status,
                published ? now : null,
                published ? now : null,
                published,
                "SCHEDULED".equals(status) ? now : null);
        return id;
    }

    private String series(String name, String description, String... lessonStatuses) {
        var id = UUID.randomUUID();
        var slug = name + "-" + tag;
        jdbc.update(
                "INSERT INTO content.series (id, created_at, updated_at, created_by, updated_by, slug, title,"
                        + " description, status) VALUES (?, ?, ?, 'it', 'it', ?, ?, ?, 'ongoing')",
                id,
                now,
                now,
                slug,
                "Series " + name,
                description);
        for (var i = 0; i < lessonStatuses.length; i++) {
            jdbc.update(
                    "INSERT INTO content.series_lessons (series_id, post_id, position, created_at) VALUES (?, ?, ?, ?)",
                    id,
                    post(name + "-lesson-" + i, lessonStatuses[i]),
                    i + 1,
                    now);
        }
        return slug;
    }

    @Test
    void findPublished_seriesWithPublishedAndDraftLessons_countsThePublishedOnly() {
        var slug = series("mixed", "How to start.", "PUBLISHED", "DRAFT", "PUBLISHED", "UNPUBLISHED");

        assertThat(series.findPublished(slug)).contains(new PublishedSeries(slug, "Series mixed", "How to start.", 2));
    }

    @Test
    void findPublished_emptyDescription_isTheEmptyString() {
        var slug = series("plain", "", "PUBLISHED");

        assertThat(series.findPublished(slug)).map(PublishedSeries::description).contains("");
    }

    @Test
    void findPublished_onlyDraftLessonsOrNoLesson_isEmpty() {
        assertThat(series.findPublished(series("drafts", "x", "DRAFT", "IN_REVIEW", "SCHEDULED")))
                .isEmpty();
        assertThat(series.findPublished(series("empty", "x"))).isEmpty();
    }

    @Test
    void findPublished_unknownOrNullSlug_isEmpty() {
        assertThat(series.findPublished("unknown-" + tag)).isEmpty();
        assertThat(series.findPublished(null)).isEmpty();
    }

    @Test
    void findBySlug_storedTopic_givesItsName() {
        var slug = "risk-" + tag;
        jdbc.update(
                "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                slug,
                "Risk & Sizing " + tag);

        assertThat(topics.findBySlug(slug)).contains(new TopicEntry(slug, "Risk & Sizing " + tag));
    }

    @Test
    void findBySlug_unknownOrNullSlug_isEmpty() {
        assertThat(topics.findBySlug("unknown-" + tag)).isEmpty();
        assertThat(topics.findBySlug(null)).isEmpty();
    }

    @Test
    void findTitle_seededSitePages_giveTheirTitles() {
        for (var slug : new String[] {"about", "privacy", "terms"}) {
            var stored = jdbc.queryForObject("SELECT title FROM content.site_pages WHERE slug = ?", String.class, slug);

            assertThat(sitePages.findTitle(slug)).contains(stored);
        }
    }

    @Test
    void findTitle_otherSlug_isEmpty() {
        assertThat(sitePages.findTitle("contact")).isEmpty();
        assertThat(sitePages.findTitle(null)).isEmpty();
    }
}
