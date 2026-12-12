package com.edgefromzero.app.search;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CMS-09 against PostgreSQL (skipped without Docker): {@code GET /api/v1/public/search} for each scope, without a token,
 * its validation errors and an empty result; FRM-11's forum filters passed through to the forum section, and their
 * {@code 400} cases. Every test searches for a word of its own.
 */
@SpringBootTest(properties = "management.server.port=")
@AutoConfigureMockMvc
class SiteSearchIT extends PostgresTestBase {

    private static final String SEARCH = "/api/v1/public/search";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private String w;
    private String postSlug;
    private long threadNumber;

    private static String word() {
        var random = ThreadLocalRandom.current();
        var letters = new StringBuilder("zq");
        for (var i = 0; i < 10; i++) {
            letters.append((char) ('a' + random.nextInt(26)));
        }
        return letters.toString();
    }

    @BeforeEach
    void setUp() {
        w = word();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = Timestamp.from(now.minus(Duration.ofDays(1)));
        for (var i = 0; i < 2; i++) {
            var id = UUID.randomUUID();
            if (i == 0) {
                postSlug = "site-search-" + id;
            }
            jdbc.update(
                    "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                            + " excerpt, kind, body_html, body_text, status, published_at, first_published_at,"
                            + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', '<p>b</p>', ?,"
                            + " 'PUBLISHED', ?, ?, TRUE)",
                    id,
                    Timestamp.from(now),
                    Timestamp.from(now),
                    "site-search-" + id,
                    i == 0 ? "All about " + w : "Mentions it",
                    EXCERPT,
                    "The body names " + w + " once.",
                    published,
                    published);
        }
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?,"
                        + " 'article', '<p>b</p>', ?, 'DRAFT')",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                "site-search-draft-" + UUID.randomUUID(),
                "Draft " + w,
                EXCERPT,
                "Draft body " + w);
        var categoryId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Site search',"
                        + " 0, '#aabbcc', 'EVERYONE', FALSE)",
                categoryId,
                Timestamp.from(now),
                Timestamp.from(now),
                "site-" + w);
        threadNumber = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, last_reply_at)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, 'site-search', ?, ?, ?, '<p>b</p>', ?, ?)",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                threadNumber,
                categoryId,
                UUID.randomUUID(),
                "A question on " + w,
                "Has anyone seen " + w + " before?",
                Timestamp.from(now));
    }

    @Test
    void searchSite_scopeAll_answersBothSectionsWithoutAToken() throws Exception {
        mvc.perform(get(SEARCH).param("q", "  " + w + "  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.q").value(w))
                .andExpect(jsonPath("$.posts.total").value(2))
                .andExpect(jsonPath("$.posts.items", hasSize(2)))
                .andExpect(jsonPath("$.posts.items[0].slug").value(postSlug))
                .andExpect(jsonPath("$.posts.items[0].displayTitle").value("All about " + w))
                .andExpect(jsonPath("$.posts.items[0].kind").value("article"))
                .andExpect(jsonPath("$.posts.items[0].excerpt").value(EXCERPT))
                .andExpect(jsonPath("$.posts.items[0].publishedAt").isString())
                .andExpect(jsonPath("$.posts.items[0].snippet[1].text").value(w))
                .andExpect(jsonPath("$.posts.items[0].snippet[1].match").value(true))
                .andExpect(jsonPath("$.threads.total").value(1))
                .andExpect(jsonPath("$.threads.items[0].number").value(threadNumber))
                .andExpect(jsonPath("$.threads.items[0].slug").value("site-search"))
                .andExpect(jsonPath("$.threads.items[0].categorySlug").value("site-" + w))
                .andExpect(jsonPath("$.threads.items[0].categoryName").value("Site search"))
                .andExpect(jsonPath("$.threads.items[0].replyCount").value(0))
                .andExpect(jsonPath("$.threads.items[0].solved").value(false))
                .andExpect(jsonPath("$.threads.items[0].lastReplyAt").isString());
    }

    @Test
    void searchSite_scopeAll_ignoresPage() throws Exception {
        mvc.perform(get(SEARCH).param("q", w).param("page", "3").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.items", hasSize(1)))
                .andExpect(jsonPath("$.posts.items[0].slug").value(postSlug))
                .andExpect(jsonPath("$.posts.total").value(2))
                .andExpect(jsonPath("$.threads.items", hasSize(1)));
    }

    @Test
    void searchSite_scopePosts_pagesThePostsAndLeavesTheForumOut() throws Exception {
        mvc.perform(get(SEARCH)
                        .param("q", w)
                        .param("scope", "posts")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.items", hasSize(1)))
                .andExpect(jsonPath("$.posts.items[0].displayTitle").value("Mentions it"))
                .andExpect(jsonPath("$.posts.total").value(2))
                .andExpect(jsonPath("$.threads").doesNotExist());
    }

    @Test
    void searchSite_scopeForum_answersTheThreadsOnly() throws Exception {
        mvc.perform(get(SEARCH).param("q", w).param("scope", "forum"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads.items[0].title").value("A question on " + w))
                .andExpect(jsonPath("$.threads.items[0].snippet[1].match").value(true))
                .andExpect(jsonPath("$.posts").doesNotExist());
    }

    @Test
    void searchSite_noMatch_isAnEmptyResult() throws Exception {
        mvc.perform(get(SEARCH).param("q", word()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.items", hasSize(0)))
                .andExpect(jsonPath("$.posts.total").value(0))
                .andExpect(jsonPath("$.threads.items", hasSize(0)))
                .andExpect(jsonPath("$.threads.total").value(0));
    }

    @Test
    void searchSite_operatorsAndQuotes_isNoServerError() throws Exception {
        mvc.perform(get(SEARCH).param("q", "\"" + w + "' & | ! :* <-> (\\"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.total").value(2));
    }

    @Test
    void searchSite_queryTooShortOrTooLongOrMissing_isValidationFailed() throws Exception {
        for (var q : new String[] {"a", "  a  ", "x".repeat(101)}) {
            mvc.perform(get(SEARCH).param("q", q))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        mvc.perform(get(SEARCH))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void searchSite_badScope_isValidationFailed() throws Exception {
        mvc.perform(get(SEARCH).param("q", w).param("scope", "replies"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void searchSite_badPaging_isValidationFailed() throws Exception {
        for (var paging : new String[][] {{"-1", "20"}, {"0", "0"}, {"0", "101"}}) {
            mvc.perform(get(SEARCH)
                            .param("q", w)
                            .param("scope", "posts")
                            .param("page", paging[0])
                            .param("size", paging[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void searchSite_forumFilters_narrowTheForumSectionOnly() throws Exception {
        mvc.perform(get(SEARCH).param("q", w).param("category", "site-" + w).param("solved", "first"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.total").value(2))
                .andExpect(jsonPath("$.threads.total").value(1))
                .andExpect(jsonPath("$.threads.items[0].number").value(threadNumber))
                .andExpect(jsonPath("$.threads.items[0].tags", hasSize(0)));
        mvc.perform(get(SEARCH).param("q", w).param("scope", "forum").param("solved", "ONLY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads.total").value(0))
                .andExpect(jsonPath("$.threads.items", hasSize(0)));
    }

    @Test
    void searchSite_unknownCategoryOrTag_isAnEmptyForumSection() throws Exception {
        mvc.perform(get(SEARCH).param("q", w).param("scope", "forum").param("category", "no-such-" + w))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads.total").value(0));
        mvc.perform(get(SEARCH).param("q", w).param("scope", "forum").param("tag", "no-such-" + w))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads.total").value(0));
    }

    @Test
    void searchSite_blankFilters_countAsAbsent() throws Exception {
        mvc.perform(get(SEARCH)
                        .param("q", w)
                        .param("scope", "posts")
                        .param("category", "")
                        .param("tag", " ")
                        .param("solved", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.total").value(2));
    }

    @Test
    void searchSite_forumFilterWithScopePosts_isValidationFailed() throws Exception {
        for (var filter : new String[][] {{"category", "site-" + w}, {"tag", "risk"}, {"solved", "only"}}) {
            mvc.perform(get(SEARCH).param("q", w).param("scope", "posts").param(filter[0], filter[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void searchSite_badSolvedValue_isValidationFailed() throws Exception {
        for (var solved : new String[] {"any", "yes", "true"}) {
            mvc.perform(get(SEARCH).param("q", w).param("scope", "forum").param("solved", solved))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }
}
