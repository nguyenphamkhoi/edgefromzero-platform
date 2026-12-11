package com.edgefromzero.content.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Element;

/**
 * CMS-10 against PostgreSQL (skipped without Docker): {@code /rss.xml} for an anonymous visitor, the 30 newest Published
 * Posts only, parsed with a namespace-aware parser, its headers, and the channel title from the site settings. The
 * database is shared, so each test's Posts are newer than every Post already stored.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RssFeedIT extends PostgresTestBase {

    private static final String PATH = "/rss.xml";
    private static final String RSS = "application/rss+xml;charset=UTF-8";
    private static final String CACHE = "public, max-age=600";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CachedSiteSettings siteSettingsCache;

    @Autowired
    private PlatformTransactionManager transactions;

    private String tag;
    private Instant base;
    private int minute;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        var newest = jdbc.queryForObject("SELECT max(published_at) FROM content.posts", Timestamp.class);
        var now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        base = newest == null || newest.toInstant().isBefore(now)
                ? now
                : newest.toInstant().truncatedTo(ChronoUnit.SECONDS).plus(Duration.ofDays(1));
        minute = 0;
    }

    @AfterEach
    void tearDown() {
        new SiteSettingRows(jdbc, siteSettingsCache).clear();
    }

    /** A Post stored as the workflow leaves it, newer than the one before; Unpublished keeps its {@code published_at}. */
    private String post(String name, String status, String kind, String errorText) {
        var slug = name + "-" + tag;
        var published = base.plus(Duration.ofMinutes(++minute));
        var postId = UUID.randomUUID();
        var stamp = Timestamp.from(published);
        var hasDate = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, error_text, body_html, body_text, status, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, ?, ?, '<p>Words</p>', 'Words', ?, ?,"
                        + " ?, ?)",
                postId,
                stamp,
                stamp,
                slug,
                "Title & <" + name + ">",
                EXCERPT,
                kind,
                errorText,
                status,
                hasDate ? stamp : null,
                hasDate ? stamp : null,
                hasDate);
        for (var topic : List.of("Risk", "Python")) {
            var topicId = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                            + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                    topicId,
                    stamp,
                    stamp,
                    topic.toLowerCase() + "-" + name + "-" + tag,
                    topic + " " + name + " " + tag);
            jdbc.update(
                    "INSERT INTO content.post_topics (post_id, topic_id, created_at) VALUES (?, ?, ?)",
                    postId,
                    topicId,
                    stamp);
        }
        return slug;
    }

    private Element channel() throws Exception {
        var body = mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(content().contentType(RSS))
                .andExpect(header().string("Cache-Control", CACHE))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var rss = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(body))
                .getDocumentElement();
        assertThat(rss.getLocalName()).isEqualTo("rss");
        assertThat(rss.getAttribute("version")).isEqualTo("2.0");
        return (Element) rss.getElementsByTagNameNS(null, "channel").item(0);
    }

    private static List<Element> items(Element channel) {
        var list = channel.getElementsByTagNameNS(null, "item");
        var result = new ArrayList<Element>();
        for (var i = 0; i < list.getLength(); i++) {
            result.add((Element) list.item(i));
        }
        return result;
    }

    private static String text(Element parent, String name) {
        return parent.getElementsByTagNameNS(null, name).item(0).getTextContent();
    }

    private static String slugOf(Element item) {
        var link = text(item, "link");
        return link.substring(link.indexOf("/posts/") + "/posts/".length(), link.length() - 1);
    }

    @Test
    void viewRssFeed_31PublishedDraftAndUnpublished_lists30NewestPublishedWithoutToken() throws Exception {
        var published = new ArrayList<String>();
        for (var i = 0; i < 31; i++) {
            published.add(0, post("p" + i, "PUBLISHED", "article", null));
        }
        post("draft", "DRAFT", "article", null);
        post("gone", "UNPUBLISHED", "article", null);

        var channel = channel();

        var items = items(channel);
        assertThat(items).extracting(RssFeedIT::slugOf).containsExactlyElementsOf(published.subList(0, 30));
        var first = items.get(0);
        assertThat(text(first, "title")).isEqualTo("Title & <p30>");
        assertThat(text(first, "link")).startsWith("http").endsWith("/posts/" + published.get(0) + "/");
        assertThat(text(first, "guid")).isEqualTo(text(first, "link"));
        assertThat(((Element) first.getElementsByTagNameNS(null, "guid").item(0)).getAttribute("isPermaLink"))
                .isEqualTo("true");
        assertThat(text(first, "description")).isEqualTo(EXCERPT);
        assertThat(text(first, "pubDate")).endsWith(" GMT");
        assertThat(text(channel, "lastBuildDate")).isEqualTo(text(first, "pubDate"));
        var categories = first.getElementsByTagNameNS(null, "category");
        assertThat(List.of(
                        categories.item(0).getTextContent(), categories.item(1).getTextContent()))
                .containsExactly("Python p30 " + tag, "Risk p30 " + tag);
        assertThat(text(channel, "language")).isEqualTo("en");
        assertThat(channel.getElementsByTagNameNS("http://www.w3.org/2005/Atom", "link")
                        .getLength())
                .isEqualTo(1);
    }

    @Test
    void viewRssFeed_postUnpublished_leavesTheFeed() throws Exception {
        var slug = post("live", "PUBLISHED", "gotcha", "KeyError: 'close'");
        var first = items(channel()).get(0);
        assertThat(slugOf(first)).isEqualTo(slug);
        assertThat(text(first, "title")).isEqualTo("KeyError: 'close'");

        jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED' WHERE slug = ?", slug);

        assertThat(items(channel())).extracting(RssFeedIT::slugOf).doesNotContain(slug);
    }

    @Test
    void viewRssFeed_siteNameChanged_titlesTheChannel() throws Exception {
        var settings = new SiteSettingRows(jdbc, siteSettingsCache);
        assertThat(text(channel(), "title")).isEqualTo("EdgeFromZero");

        settings.set("site.name", "\"Feed " + tag + " & Co\"");
        settings.set("site.description", "\"About " + tag + "\"");

        var channel = channel();
        assertThat(text(channel, "title")).isEqualTo("Feed " + tag + " & Co");
        assertThat(text(channel, "description")).isEqualTo("About " + tag);
    }

    @Test
    void viewRssFeed_head_answersTheFeedHeaders() throws Exception {
        // The servlet container drops the body of a HEAD answer; MockMvc keeps it, so only the headers are checked.
        mvc.perform(head(PATH))
                .andExpect(status().isOk())
                .andExpect(content().contentType(RSS))
                .andExpect(header().string("Cache-Control", CACHE));
    }

    @Test
    void viewRssFeed_noPublishedPost_isAValidChannelWithoutItems() throws Exception {
        post("only", "PUBLISHED", "article", null);
        // The database is shared, so the empty blog is read inside a change that is rolled back: it takes every
        // Published
        // Post off the site, and the request joins it (MockMvc runs in this thread).
        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED' WHERE status = 'PUBLISHED'");
            try {
                var channel = channel();
                assertThat(items(channel)).isEmpty();
                assertThat(channel.getElementsByTagNameNS(null, "lastBuildDate").getLength())
                        .isZero();
                assertThat(text(channel, "title")).isEqualTo("EdgeFromZero");
                assertThat(text(channel, "link")).startsWith("http").endsWith("/");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            } finally {
                transaction.setRollbackOnly();
            }
        });

        assertThat(items(channel())).isNotEmpty();
    }
}
