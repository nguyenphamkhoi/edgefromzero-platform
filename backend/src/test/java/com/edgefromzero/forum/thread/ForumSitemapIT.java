package com.edgefromzero.forum.thread;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.forum.facade.ForumSitemap;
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

/**
 * CMS-11 against PostgreSQL (skipped without Docker): {@link ForumSitemap} lists visible, not deleted Threads by newest
 * activity, pages them without a gap or a repeat even when activities are equal, and gives each Category its newest
 * visible activity. Rows carry this test's own suffix or Thread numbers.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class ForumSitemapIT extends PostgresTestBase {

    @Autowired
    private ForumSitemap sitemap;

    @Autowired
    private JdbcTemplate jdbc;

    private String tag;
    private Instant now;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    private UUID category(String name) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, slug, name, colour)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?, '#336699')",
                id,
                Timestamp.from(now.minus(Duration.ofDays(30))),
                Timestamp.from(now.minus(Duration.ofDays(30))),
                name + "-" + tag,
                "Sitemap " + tag);
        return id;
    }

    private long thread(UUID categoryId, String status, boolean deleted, Instant lastReplyAt) {
        var number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, last_reply_at,"
                        + " deleted_at) VALUES (?, ?, ?, 'it', 'it', ?, 'a-thread', ?, ?, 'How do I size a position?',"
                        + " '<p>x</p>', 'x', ?, ?, ?)",
                UUID.randomUUID(),
                Timestamp.from(now.minus(Duration.ofDays(5))),
                Timestamp.from(now),
                number,
                categoryId,
                UUID.randomUUID(),
                status,
                Timestamp.from(lastReplyAt),
                deleted ? Timestamp.from(now) : null);
        return number;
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
    void threads_pagesOfTwo_listTheVisibleOnesOnceNewestFirstEvenWithEqualActivity() {
        var categoryId = category("threads");
        var same = now.minus(Duration.ofMinutes(10)).plusMillis(123);
        var first = thread(categoryId, "VISIBLE", false, same);
        var second = thread(categoryId, "VISIBLE", false, same);
        var third = thread(categoryId, "VISIBLE", false, same);
        var hidden = thread(categoryId, "HIDDEN", false, same);
        var pending = thread(categoryId, "PENDING_APPROVAL", false, same);
        var deleted = thread(categoryId, "VISIBLE", true, same);

        var entries = all(sitemap::threads, 2);

        assertThat(entries).extracting(SitemapEntry::path).doesNotHaveDuplicates();
        assertThat(entries).extracting(SitemapEntry::lastModified).isSortedAccordingTo((a, b) -> b.compareTo(a));
        assertThat(entries)
                .extracting(SitemapEntry::path)
                .containsSubsequence(
                        "/forum/t/" + third + "/a-thread",
                        "/forum/t/" + second + "/a-thread",
                        "/forum/t/" + first + "/a-thread")
                .doesNotContain(
                        "/forum/t/" + hidden + "/a-thread",
                        "/forum/t/" + pending + "/a-thread",
                        "/forum/t/" + deleted + "/a-thread");
        assertThat(entries)
                .filteredOn(entry -> entry.path().equals("/forum/t/" + first + "/a-thread"))
                .extracting(SitemapEntry::lastModified)
                .containsExactly(same);
    }

    @Test
    void categories_newestVisibleActivity_elseTheirUpdateTime() {
        var busy = category("busy");
        var visibleActivity = now.minus(Duration.ofHours(3));
        thread(busy, "VISIBLE", false, visibleActivity);
        thread(busy, "HIDDEN", false, now.minus(Duration.ofHours(1)));
        category("quiet");

        var entries = all(sitemap::categories, 1);

        assertThat(entries).extracting(SitemapEntry::path).doesNotHaveDuplicates();
        assertThat(entries)
                .filteredOn(entry -> entry.path().endsWith("-" + tag))
                .containsExactly(
                        new SitemapEntry("/forum/c/busy-" + tag, visibleActivity),
                        new SitemapEntry("/forum/c/quiet-" + tag, now.minus(Duration.ofDays(30))));
        assertThat(sitemap.newestActivity())
                .hasValueSatisfying(newest -> assertThat(newest).isAfterOrEqualTo(visibleActivity));
    }

    @Test
    void threads_badCursor_isRefused() {
        assertThatThrownBy(() -> sitemap.threads("not-a-cursor", 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sitemap.threads("2026-12-01T00:00:00Z/x", 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sitemap.categories(null, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
