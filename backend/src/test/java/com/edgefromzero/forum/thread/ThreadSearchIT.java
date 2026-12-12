package com.edgefromzero.forum.thread;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.search.SnippetSegment;
import com.edgefromzero.forum.facade.ThreadSearch;
import com.edgefromzero.forum.facade.ThreadSearch.ThreadHit;
import com.edgefromzero.forum.facade.ThreadSearchRequest;
import com.edgefromzero.forum.facade.ThreadSearchRequest.Solved;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * CMS-09 against PostgreSQL (skipped without Docker): {@link ThreadSearch} over the title and first post of visible, not
 * deleted Threads, the rank order, the fields of a hit and plain-text snippets; FRM-11's filters (Category, Tag, Solved
 * modes). Every test searches for words of its own, so the Threads of other tests never match.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class ThreadSearchIT extends PostgresTestBase {

    @Autowired
    private ThreadSearch search;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID categoryId;
    private String categorySlug;

    /** A word made of letters only, so the English parser keeps it as one lexeme. */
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
        categorySlug = "search-" + word();
        categoryId = category(categorySlug);
    }

    private UUID category(String slug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Search tests',"
                        + " 0, '#aabbcc', 'EVERYONE', FALSE)",
                id,
                now,
                now,
                slug);
        return id;
    }

    private UUID thread(String title, String body, String status, boolean deleted, int hoursAgo) {
        return thread(categoryId, title, body, status, deleted, hoursAgo);
    }

    private UUID thread(UUID category, String title, String body, String status, boolean deleted, int hoursAgo) {
        var id = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var activity = Timestamp.from(now.minus(Duration.ofHours(hoursAgo)));
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " number, slug, category_id, author_id, title, first_body_html, first_body_text, status,"
                        + " last_reply_at) VALUES (?, ?, ?, 'it', 'it', 0, ?, nextval('forum.thread_number_seq'),"
                        + " 'search-thread', ?, ?, ?, '<p>body</p>', ?, ?, ?)",
                id,
                activity,
                activity,
                deleted ? Timestamp.from(now) : null,
                category,
                UUID.randomUUID(),
                title,
                body,
                status,
                activity);
        return id;
    }

    private UUID visible(String title, String body, int hoursAgo) {
        return thread(title, body, "VISIBLE", false, hoursAgo);
    }

    private long number(UUID id) {
        return jdbc.queryForObject("SELECT number FROM forum.threads WHERE id = ?", Long.class, id);
    }

    private UUID reply(UUID threadId, String body) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, thread_id,"
                        + " number, author_id, body_html, body_text) VALUES (?, ?, ?, 'it', 'it', 0, ?, 1, ?, '<p>r</p>',"
                        + " ?)",
                id,
                now,
                now,
                threadId,
                UUID.randomUUID(),
                body);
        jdbc.update("UPDATE forum.threads SET reply_count = 1 WHERE id = ?", threadId);
        return id;
    }

    /** Accepts a new Reply of the Thread, so it is Solved. */
    private void solve(UUID threadId) {
        var replyId = reply(threadId, "The answer.");
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE id = ?", replyId, threadId);
    }

    /** A new Tag with the slug {@code slug}, carried by {@code threadIds}. */
    private void tag(String slug, UUID... threadIds) {
        var tagId = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                tagId,
                now,
                now,
                slug,
                "Tag " + slug);
        for (var threadId : threadIds) {
            jdbc.update(
                    "INSERT INTO forum.thread_tags (thread_id, tag_id, created_at) VALUES (?, ?, ?)",
                    threadId,
                    tagId,
                    now);
        }
    }

    private ThreadSearch.ThreadHits find(String q, int page, int size) {
        return search.search(new ThreadSearchRequest(q, null, null, Solved.ANY), page, size);
    }

    private ThreadSearch.ThreadHits find(String q, String category, String tag, Solved solved) {
        return search.search(new ThreadSearchRequest(q, category, tag, solved), 0, 20);
    }

    @Test
    void search_titleHitAndBodyHit_ranksTheTitleFirstThenLatestActivity() {
        var w = word();
        var inBody = visible("A question about something", "Some words and then " + w + " in the post.", 1);
        var inTitle = visible("All about " + w + " here", "Nothing special in this post at all.", 30);
        var older = visible("Twin question here", "A twin post that names " + w + " once.", 20);
        var newer = visible("Twin question here", "A twin post that names " + w + " once.", 10);

        var hits = find(w, 0, 20);

        assertThat(hits.total()).isEqualTo(4);
        assertThat(hits.items())
                .extracting(ThreadHit::number)
                .containsExactly(number(inTitle), number(inBody), number(newer), number(older));
    }

    @Test
    void search_hit_carriesCategoryRepliesSolvedAndActivity() {
        var w = word();
        var id = visible("Solved question " + w, "The first post.", 2);
        var replyId = reply(id, "The answer.");
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE id = ?", replyId, id);
        var lastReplyAt =
                jdbc.queryForObject("SELECT last_reply_at FROM forum.threads WHERE id = ?", Timestamp.class, id);

        var hit = find(w, 0, 20).items().getFirst();

        assertThat(hit.number()).isEqualTo(number(id));
        assertThat(hit.slug()).isEqualTo("search-thread");
        assertThat(hit.title()).isEqualTo("Solved question " + w);
        assertThat(hit.categorySlug()).isEqualTo(categorySlug);
        assertThat(hit.categoryName()).isEqualTo("Search tests");
        assertThat(hit.replyCount()).isEqualTo(1);
        assertThat(hit.solved()).isTrue();
        assertThat(hit.lastReplyAt()).isEqualTo(lastReplyAt.toInstant());
    }

    @Test
    void search_hit_carriesTheThreadsTagsByName() {
        var w = word();
        var tagged = visible("Tagged question " + w, "The first post.", 1);
        var plain = visible("Plain question " + w, "The first post.", 2);
        var now = Timestamp.from(Instant.now());
        var risk = UUID.randomUUID();
        var alpha = UUID.randomUUID();
        var insert = "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                + " VALUES (?, ?, ?, 'it', 'it', ?, ?)";
        jdbc.update(insert, risk, now, now, "zr-" + w, "Zr " + w);
        jdbc.update(insert, alpha, now, now, "za-" + w, "Za " + w);
        for (var tagId : new UUID[] {risk, alpha}) {
            jdbc.update(
                    "INSERT INTO forum.thread_tags (thread_id, tag_id, created_at) VALUES (?, ?, ?)",
                    tagged,
                    tagId,
                    now);
        }

        var hits = find(w, 0, 20).items();

        assertThat(hits).extracting(ThreadHit::number).containsExactly(number(tagged), number(plain));
        assertThat(hits.get(0).tags())
                .containsExactly(
                        new ThreadSearch.ThreadHitTag("za-" + w, "Za " + w),
                        new ThreadSearch.ThreadHitTag("zr-" + w, "Zr " + w));
        assertThat(hits.get(1).tags()).isEmpty();
    }

    @Test
    void search_hiddenPendingAndDeletedThreads_neverMatch() {
        var w = word();
        thread("Hidden thread " + w, "Body " + w, "HIDDEN", false, 1);
        thread("Pending thread " + w, "Body " + w, "PENDING_APPROVAL", false, 1);
        thread("Deleted thread " + w, "Body " + w, "VISIBLE", true, 1);

        var hits = find(w, 0, 20);

        assertThat(hits.items()).isEmpty();
        assertThat(hits.total()).isZero();
    }

    @Test
    void search_wordOnlyInAReply_findsNoThread() {
        var w = word();
        var id = visible("A question without the word", "The first post.", 1);
        reply(id, "A reply that names " + w + ".");

        assertThat(find(w, 0, 20).total()).isZero();
    }

    @Test
    void search_inflectedQuery_findsTheStem() {
        var w = word();
        var id = visible("Notes on " + w + " today", "We read the manual twice.", 1);

        var hits = find("reading " + w, 0, 20);

        assertThat(hits.items()).extracting(ThreadHit::number).containsExactly(number(id));
        assertThat(hits.items().getFirst().solved()).isFalse();
    }

    @Test
    void search_queryWithOperatorsAndQuotes_answersWithoutError() {
        var w = word();
        var id = visible("Operators " + w + " thread", "Body.", 1);

        var odd = find("\"" + w + "' OR 1=1; -- & | ! :* <-> ( \\", 0, 20);
        var operators = find(w + " & | ! :* <-> ( \\ '" + w + "'", 0, 20);
        var stopWordsOnly = find("the a of", 0, 20);

        assertThat(odd.total()).isNotNegative();
        assertThat(operators.items()).extracting(ThreadHit::number).contains(number(id));
        assertThat(stopWordsOnly.total()).isZero();
    }

    @Test
    void search_postWithMarkupAndMarkers_givesPlainTextSegments() {
        var w = word();
        visible(
                "Snippet thread " + w,
                "Before the match <script>alert(1)</script> comes " + w + "\u0001 and\u0002 the text after it ends.",
                1);

        var snippet = find(w, 0, 20).items().getFirst().snippet();

        assertThat(snippet)
                .filteredOn(SnippetSegment::match)
                .extracting(SnippetSegment::text)
                .containsExactly(w);
        var text = snippet.stream().map(SnippetSegment::text).reduce("", String::concat);
        assertThat(text).contains("Before the match", "the text after it ends").doesNotContain("<script>");
        assertThat(text).doesNotContain("\u0001", "\u0002");
    }

    @Test
    void search_secondPage_givesTheNextHitAndTheSameTotal() {
        var w = word();
        var first = visible("Paged thread " + w, "Body.", 1);
        var second = visible("Paged thread " + w, "Body.", 2);

        var page0 = find(w, 0, 1);
        var page1 = find(w, 1, 1);

        assertThat(page0.items()).extracting(ThreadHit::number).containsExactly(number(first));
        assertThat(page1.items()).extracting(ThreadHit::number).containsExactly(number(second));
        assertThat(page1.total()).isEqualTo(2);
    }

    @Test
    void search_categoryFilter_keepsTheThreadsOfThatCategoryOnly() {
        var w = word();
        var otherSlug = "other-" + word();
        var other = category(otherSlug);
        var mine = visible("Category question " + w, "Body.", 1);
        var theirs = thread(other, "Category question " + w, "Body.", "VISIBLE", false, 2);

        assertThat(find(w, categorySlug, null, Solved.ANY).items())
                .extracting(ThreadHit::number)
                .containsExactly(number(mine));
        var hits = find(w, otherSlug, null, Solved.ANY);
        assertThat(hits.items()).extracting(ThreadHit::number).containsExactly(number(theirs));
        assertThat(hits.total()).isEqualTo(1);
    }

    @Test
    void search_tagFilter_keepsTheThreadsCarryingTheTagOnly() {
        var w = word();
        var tagged = visible("Tag question " + w, "Body.", 1);
        var otherTag = visible("Tag question " + w, "Body.", 2);
        visible("Tag question " + w, "Body.", 3);
        tag("t-" + w, tagged);
        tag("o-" + w, otherTag);

        var hits = find(w, null, "t-" + w, Solved.ANY);

        assertThat(hits.items()).extracting(ThreadHit::number).containsExactly(number(tagged));
        assertThat(hits.total()).isEqualTo(1);
    }

    @Test
    void search_solvedOnly_keepsTheThreadsWithAnAcceptedAnswerOnly() {
        var w = word();
        var solved = visible("Solved filter " + w, "Body.", 2);
        visible("Solved filter " + w, "Body.", 1);
        solve(solved);

        var hits = find(w, null, null, Solved.ONLY);

        assertThat(hits.items()).extracting(ThreadHit::number).containsExactly(number(solved));
        assertThat(hits.items().getFirst().solved()).isTrue();
        assertThat(hits.total()).isEqualTo(1);
    }

    @Test
    void search_filtersCombined_keepOnlyTheThreadsMatchingEveryFilterAndTheText() {
        var w = word();
        var other = category("other-" + word());
        var all = visible("Combined " + w, "Body.", 1);
        var wrongCategory = thread(other, "Combined " + w, "Body.", "VISIBLE", false, 2);
        var untagged = visible("Combined " + w, "Body.", 3);
        var unsolved = visible("Combined " + w, "Body.", 4);
        var otherText = visible("Combined without the word", "Body.", 5);
        for (var id : new UUID[] {all, wrongCategory, untagged, otherText}) {
            solve(id);
        }
        tag("c-" + w, all, wrongCategory, unsolved, otherText);

        var hits = find(w, categorySlug, "c-" + w, Solved.ONLY);

        assertThat(hits.items()).extracting(ThreadHit::number).containsExactly(number(all));
        assertThat(hits.total()).isEqualTo(1);
    }

    @Test
    void search_solvedFirst_ordersSolvedThreadsFirstEachGroupByRankThenActivity() {
        var w = word();
        var unsolvedNewer = visible("Twin question", "A twin post that names " + w + " once.", 1);
        var solvedOlder = visible("Twin question", "A twin post that names " + w + " once.", 10);
        var solvedTitle = visible("All about " + w, "A post with nothing in it.", 20);
        var unsolvedTitle = visible("All about " + w, "A post with nothing in it.", 30);
        solve(solvedOlder);
        solve(solvedTitle);

        var any = find(w, null, null, Solved.ANY);
        var first = find(w, null, null, Solved.FIRST);

        assertThat(any.items())
                .extracting(ThreadHit::number)
                .containsExactly(
                        number(solvedTitle), number(unsolvedTitle), number(unsolvedNewer), number(solvedOlder));
        assertThat(first.items())
                .extracting(ThreadHit::number)
                .containsExactly(
                        number(solvedTitle), number(solvedOlder), number(unsolvedTitle), number(unsolvedNewer));
        assertThat(first.total()).isEqualTo(4);
    }

    @Test
    void search_unknownCategoryOrTagSlug_findsNothing() {
        var w = word();
        var id = visible("Known question " + w, "Body.", 1);
        tag("k-" + w, id);

        var unknownCategory = find(w, "no-such-" + w, null, Solved.ANY);
        var unknownTag = find(w, null, "no-such-" + w, Solved.ANY);

        assertThat(unknownCategory.items()).isEmpty();
        assertThat(unknownCategory.total()).isZero();
        assertThat(unknownTag.items()).isEmpty();
        assertThat(unknownTag.total()).isZero();
    }

    @Test
    void search_hiddenPendingAndDeletedThreads_neverMatchUnderAnyFilter() {
        var w = word();
        var hidden = thread("Hidden thread " + w, "Body " + w, "HIDDEN", false, 1);
        var pending = thread("Pending thread " + w, "Body " + w, "PENDING_APPROVAL", false, 1);
        var deleted = thread("Deleted thread " + w, "Body " + w, "VISIBLE", true, 1);
        for (var id : new UUID[] {hidden, pending, deleted}) {
            solve(id);
        }
        tag("h-" + w, hidden, pending, deleted);

        for (var solved : Solved.values()) {
            assertThat(find(w, categorySlug, "h-" + w, solved).total()).isZero();
            assertThat(find(w, categorySlug, null, solved).total()).isZero();
            assertThat(find(w, null, "h-" + w, solved).total()).isZero();
        }
    }

    @Test
    void search_wordOnlyInAReply_findsNoThreadUnderFilters() {
        var w = word();
        var id = visible("A question without the word", "The first post.", 1);
        var replyId = reply(id, "A reply that names " + w + ".");
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE id = ?", replyId, id);
        tag("r-" + w, id);

        assertThat(find(w, categorySlug, "r-" + w, Solved.ONLY).total()).isZero();
        assertThat(find(w, categorySlug, null, Solved.FIRST).total()).isZero();
    }
}
