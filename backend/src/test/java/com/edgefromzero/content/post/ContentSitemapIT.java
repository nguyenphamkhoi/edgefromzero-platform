package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.content.facade.ContentSitemap;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;

/**
 * CMS-11 against PostgreSQL (skipped without Docker): {@link ContentSitemap} reads Published Posts only, pages by slug
 * without a gap or a repeat, and gives the site pages in their order. Rows carry this test's own suffix.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class ContentSitemapIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private ContentSitemap sitemap;

    @Autowired
    private JdbcTemplate jdbc;

    private String tag;
    private Instant now;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    private void post(String name, String status, String kind, @Nullable Instant publishedAt) {
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, error_text, body_html, body_text, status, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, 'Sitemap', ?, ?, ?, '<p>b</p>', 'b', ?, ?,"
                        + " ?, ?)",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                name + "-" + tag,
                EXCERPT,
                kind,
                "gotcha".equals(kind) ? "Error: it broke" : null,
                status,
                publishedAt == null ? null : Timestamp.from(publishedAt),
                publishedAt == null ? null : Timestamp.from(publishedAt),
                publishedAt != null);
    }

    private static List<SitemapEntry> all(BiFunction<String, Integer, SitemapPage> source, int limit) {
        var result = new ArrayList<SitemapEntry>();
        String after = null;
        do {
            var page = source.apply(after, limit);
            assertThat(page.entries()).hasSizeLessThanOrEqualTo(limit);
            result.addAll(page.entries());
            after = page.next();
        } while (after != null);
        return result;
    }

    @Test
    void posts_pagesOfTwo_listEveryPublishedPostOnceInSlugOrder() {
        var published = now.minus(Duration.ofDays(1));
        for (var name : List.of("a", "b", "c", "d", "e")) {
            post("sitemap-" + name, "PUBLISHED", "article", published);
        }
        post("sitemap-draft", "DRAFT", "article", null);

        var paths = all(sitemap::posts, 2).stream().map(SitemapEntry::path).toList();

        assertThat(paths).doesNotHaveDuplicates().isSorted();
        assertThat(paths.stream().filter(path -> path.endsWith("-" + tag + "/")))
                .containsExactly(
                        "/posts/sitemap-a-" + tag + "/",
                        "/posts/sitemap-b-" + tag + "/",
                        "/posts/sitemap-c-" + tag + "/",
                        "/posts/sitemap-d-" + tag + "/",
                        "/posts/sitemap-e-" + tag + "/");
    }

    @Test
    void newestChange_newerArticleThenGotcha_movesThePostsAlwaysAndTheGotchasOnlyForTheGotcha() {
        // Later than any Post other tests left; removed again so no feed or list sees them.
        var before = sitemap.newestGotchaChange();
        var later = sitemap.newestPostChange().orElse(now).truncatedTo(ChronoUnit.SECONDS);
        var article = later.plus(Duration.ofDays(1));
        var gotcha = later.plus(Duration.ofDays(2));
        try {
            post("sitemap-article", "PUBLISHED", "article", article);
            post("sitemap-draft-gotcha", "DRAFT", "gotcha", null);

            assertThat(sitemap.newestPostChange()).contains(article);
            assertThat(sitemap.newestGotchaChange()).isEqualTo(before);

            post("sitemap-gotcha", "PUBLISHED", "gotcha", gotcha);

            assertThat(sitemap.newestGotchaChange()).contains(gotcha);
            assertThat(sitemap.newestPostChange()).contains(gotcha);
        } finally {
            jdbc.update(
                    "DELETE FROM content.posts WHERE slug IN (?, ?)",
                    "sitemap-article-" + tag,
                    "sitemap-gotcha-" + tag);
        }
    }

    @Test
    void sitePages_seeded_answersAboutPrivacyTermsInOrder() {
        assertThat(sitemap.sitePages())
                .extracting(SitemapEntry::path)
                .containsExactly("/about/", "/privacy/", "/terms/");
    }

    @Test
    void posts_limitOutOfRange_isRefused() {
        assertThatThrownBy(() -> sitemap.posts(null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sitemap.series(null, SitemapPage.MAX_SIZE + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
