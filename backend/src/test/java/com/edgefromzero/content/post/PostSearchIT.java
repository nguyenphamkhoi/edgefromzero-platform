package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.search.SnippetSegment;
import com.edgefromzero.content.facade.PostSearch;
import com.edgefromzero.content.facade.PostSearch.PostHit;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * CMS-09 against PostgreSQL (skipped without Docker): {@link PostSearch} over Published Posts only, the rank order, the
 * Error text hit first, stemming, operators in the query and plain-text snippets. Every test searches for words of its
 * own, so the Posts of other tests never match.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class PostSearchIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private PostSearch search;

    @Autowired
    private JdbcTemplate jdbc;

    /** A word made of letters only, so the English parser keeps it as one lexeme. */
    private static String word() {
        var random = ThreadLocalRandom.current();
        var letters = new StringBuilder("zq");
        for (var i = 0; i < 10; i++) {
            letters.append((char) ('a' + random.nextInt(26)));
        }
        return letters.toString();
    }

    private UUID post(String status, String kind, String title, String errorText, String body, int daysAgo) {
        var id = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = now.minus(Duration.ofDays(daysAgo));
        var everPublished = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, error_text, body_html, body_text, status, published_at, scheduled_at,"
                        + " first_published_at, slug_frozen)"
                        + " VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, ?, ?, '<p>body</p>', ?, ?, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                Timestamp.from(now),
                "search-" + id,
                title,
                EXCERPT,
                kind,
                errorText,
                body,
                status,
                "PUBLISHED".equals(status) ? Timestamp.from(published) : null,
                "SCHEDULED".equals(status) ? Timestamp.from(now.plus(Duration.ofDays(1))) : null,
                everPublished ? Timestamp.from(published) : null,
                everPublished);
        return id;
    }

    private UUID published(String title, String body, int daysAgo) {
        return post("PUBLISHED", "article", title, null, body, daysAgo);
    }

    private static String slug(UUID id) {
        return "search-" + id;
    }

    @Test
    void search_titleHitAndBodyHit_ranksTheTitleFirstThenNewest() {
        var w = word();
        var inBody = published("A post about something", "Some words and then " + w + " in the body.", 1);
        var inTitle = published("All about " + w, "Nothing special in this body text at all.", 30);
        var olderTwin = published("Twin post", "A twin body that names " + w + " once.", 20);
        var newerTwin = published("Twin post", "A twin body that names " + w + " once.", 10);

        var hits = search.search(w, 0, 20);

        assertThat(hits.total()).isEqualTo(4);
        assertThat(hits.items())
                .extracting(PostHit::slug)
                .containsExactly(slug(inTitle), slug(inBody), slug(newerTwin), slug(olderTwin));
    }

    @Test
    void search_gotchaErrorTextContainsQuery_ranksAboveVectorHits() {
        var w = word();
        var article = published(w + " " + w + " explained", "The body repeats " + w + " and " + w + " again.", 1);
        var error = "TypeError: Cannot read properties of undefined (reading '" + w + "')";
        var gotcha = post("PUBLISHED", "gotcha", "A gotcha", error, "Why this happens and how to fix it.", 5);

        var byWord = search.search(w, 0, 20);
        var pasted = search.search(error, 0, 20);

        assertThat(byWord.items()).extracting(PostHit::slug).containsExactly(slug(gotcha), slug(article));
        assertThat(byWord.items().getFirst().displayTitle()).isEqualTo(error);
        assertThat(byWord.items().get(1).displayTitle()).isEqualTo(w + " " + w + " explained");
        assertThat(pasted.items()).extracting(PostHit::slug).first().isEqualTo(slug(gotcha));
    }

    @Test
    void search_likeWildcardsInQuery_areMatchedLiterally() {
        var w = word();
        var exact = post("PUBLISHED", "gotcha", "A gotcha", "Disk at 100%_" + w + " full", "Body text.", 1);
        post("PUBLISHED", "gotcha", "Another gotcha", "Disk at 100ab" + w + " full", "Body text.", 1);

        var hits = search.search("100%_" + w, 0, 20);

        assertThat(hits.items()).extracting(PostHit::slug).containsExactly(slug(exact));
        assertThat(hits.total()).isEqualTo(1);
    }

    @Test
    void search_inflectedQuery_findsTheStem() {
        var w = word();
        var id = published("Notes " + w, "We read the manual twice.", 1);

        var hits = search.search("reading " + w, 0, 20);

        assertThat(hits.items()).extracting(PostHit::slug).containsExactly(slug(id));
    }

    @Test
    void search_wordOnlyInPostsThatAreNotPublished_findsNothing() {
        var w = word();
        for (var status : new String[] {"DRAFT", "IN_REVIEW", "SCHEDULED", "UNPUBLISHED"}) {
            post(status, "article", "Hidden " + w, null, "Body with " + w + ".", 1);
        }
        post("DRAFT", "gotcha", "Hidden gotcha", "Draft error " + w, "Body.", 1);

        var hits = search.search(w, 0, 20);

        assertThat(hits.items()).isEmpty();
        assertThat(hits.total()).isZero();
    }

    @Test
    void search_postUnpublished_leavesTheResultsAtTheNextQuery() {
        var w = word();
        var id = published("Soon gone " + w, "Body.", 1);
        assertThat(search.search(w, 0, 20).total()).isEqualTo(1);

        jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED', published_at = NULL WHERE id = ?", id);

        assertThat(search.search(w, 0, 20).total()).isZero();
    }

    @Test
    void search_queryWithOperatorsAndQuotes_answersWithoutError() {
        var w = word();
        var id = published("Operators " + w, "Body.", 1);

        var odd = search.search("\"" + w + "' OR 1=1; -- & | ! :* <-> ( \\", 0, 20);
        var operators = search.search(w + " & | ! :* <-> ( \\ '" + w + "'", 0, 20);
        var stopWordsOnly = search.search("the a of", 0, 20);

        assertThat(odd.total()).isNotNegative();
        assertThat(operators.items()).extracting(PostHit::slug).contains(slug(id));
        assertThat(stopWordsOnly.total()).isZero();
    }

    @Test
    void search_bodyWithMarkupAndMarkers_givesPlainTextSegments() {
        var w = word();
        published(
                "Snippet " + w,
                "Before the match <script>alert(1)</script> comes " + w + "\u0001 and\u0002 the text after it ends.",
                1);

        var snippet = search.search(w, 0, 20).items().getFirst().snippet();

        assertThat(snippet)
                .filteredOn(SnippetSegment::match)
                .extracting(SnippetSegment::text)
                .containsExactly(w);
        var text = snippet.stream().map(SnippetSegment::text).reduce("", String::concat);
        assertThat(text).contains("Before the match", "the text after it ends").doesNotContain("<script>");
        assertThat(text).doesNotContain("\u0001", "\u0002");
    }

    @Test
    void search_secondPage_givesTheNextHitsAndTheSameTotal() {
        var w = word();
        var first = published("Paged " + w, "Body.", 1);
        var second = published("Paged " + w, "Body.", 2);

        var page0 = search.search(w, 0, 1);
        var page1 = search.search(w, 1, 1);
        var page2 = search.search(w, 2, 1);

        assertThat(page0.items()).extracting(PostHit::slug).containsExactly(slug(first));
        assertThat(page1.items()).extracting(PostHit::slug).containsExactly(slug(second));
        assertThat(page2.items()).isEmpty();
        assertThat(page2.total()).isEqualTo(2);
    }
}
