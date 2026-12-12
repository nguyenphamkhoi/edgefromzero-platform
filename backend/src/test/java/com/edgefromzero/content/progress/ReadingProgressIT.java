package com.edgefromzero.content.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.content.facade.ContentDataExporter;
import com.edgefromzero.content.post.infrastructure.PostAccountDeletion;
import com.edgefromzero.content.progress.application.ReadingProgressExport;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * CMS-14 against PostgreSQL (skipped without Docker): mark, unmark and list over HTTP with their cases, two members
 * isolated, 20 simultaneous marks leaving one row, the export and the account-deletion subscriber.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ReadingProgressIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/me/reading-progress";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private ContentDataExporter exporter;

    private TestTokens tokens;
    private String tag;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    private String bearer(UUID member) {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, UUID member) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(member)));
    }

    private record Created(UUID id, String slug) {}

    private Created storePost(String name, String status) {
        var slug = name + "-" + tag;
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status) ? Timestamp.from(now) : null;
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at, slug_frozen)"
                        + " VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', '<p>Words</p>', 'Words', ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                Timestamp.from(now),
                slug,
                "Title " + name + " " + tag,
                EXCERPT,
                status,
                "PUBLISHED".equals(status) ? published : null,
                published,
                published != null);
        return new Created(id, slug);
    }

    private String storeSeries(Created... lessons) {
        var id = UUID.randomUUID();
        var slug = "series-" + tag;
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO content.series (id, created_at, updated_at, created_by, updated_by, slug, title,"
                        + " description, status) VALUES (?, ?, ?, 'it', 'it', ?, 'Series', '', 'ongoing')",
                id,
                now,
                now,
                slug);
        for (var i = 0; i < lessons.length; i++) {
            jdbc.update(
                    "INSERT INTO content.series_lessons (series_id, post_id, position, created_at) VALUES (?, ?, ?, ?)",
                    id,
                    lessons[i].id(),
                    i + 1,
                    now);
        }
        return slug;
    }

    private void setStatus(Created post, String status) {
        jdbc.update("UPDATE content.posts SET status = ? WHERE id = ?", status, post.id());
    }

    private int rowsOf(UUID member) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM content.reading_progress WHERE user_id = ?", Integer.class, member);
    }

    private Instant readAt(UUID member, Created post) {
        return jdbc.queryForObject(
                        "SELECT read_at FROM content.reading_progress WHERE user_id = ? AND post_id = ?",
                        Timestamp.class,
                        member,
                        post.id())
                .toInstant();
    }

    // PUT

    @Test
    void markPostRead_published_isNoContentAndPrivate() throws Exception {
        var post = storePost("stops", "PUBLISHED");

        send(put(BASE + "/" + post.id()), ada)
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "private, no-store"));

        assertThat(rowsOf(ada)).isEqualTo(1);
    }

    @Test
    void markPostRead_twice_keepsOneRowAndTheFirstTime() throws Exception {
        var post = storePost("stops", "PUBLISHED");
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());
        var first = readAt(ada, post);

        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());

        assertThat(rowsOf(ada)).isEqualTo(1);
        assertThat(readAt(ada, post)).isEqualTo(first);
    }

    @Test
    void markPostRead_draftUnpublishedOrUnknown_isNotFound() throws Exception {
        var draft = storePost("draft", "DRAFT");
        var unpublished = storePost("gone", "UNPUBLISHED");

        send(put(BASE + "/" + draft.id()), ada)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(put(BASE + "/" + unpublished.id()), ada).andExpect(status().isNotFound());
        send(put(BASE + "/" + UUID.randomUUID()), ada).andExpect(status().isNotFound());

        assertThat(rowsOf(ada)).isZero();
    }

    @Test
    void markPostRead_notAnId_isBadRequest() throws Exception {
        send(put(BASE + "/not-a-uuid"), ada).andExpect(status().isBadRequest());
    }

    @Test
    void markPostRead_twentyThreadsAtOnce_leaveOneRow() throws Exception {
        var post = storePost("race", "PUBLISHED");
        var token = bearer(ada);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(20);
        try {
            var results = new ArrayList<Future<Integer>>();
            for (var i = 0; i < 20; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(put(BASE + "/" + post.id()).header("Authorization", token))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            start.countDown();
            for (var result : results) {
                assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(204);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(rowsOf(ada)).isEqualTo(1);
    }

    // DELETE

    @Test
    void markPostUnread_marked_removesTheRow_neverMarked_isNoContentToo() throws Exception {
        var post = storePost("stops", "PUBLISHED");
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());

        send(delete(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());
        send(delete(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());

        assertThat(rowsOf(ada)).isZero();
    }

    @Test
    void markPostUnread_unknownId_isNotFound() throws Exception {
        send(delete(BASE + "/" + UUID.randomUUID()), ada)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // GET

    @Test
    void listMyReadingProgress_filtersBySeriesAndPost_newestFirst() throws Exception {
        var lesson1 = storePost("lesson-one", "PUBLISHED");
        var lesson2 = storePost("lesson-two", "PUBLISHED");
        var alone = storePost("alone", "PUBLISHED");
        var seriesSlug = storeSeries(lesson1, lesson2);
        for (var post : List.of(lesson1, alone, lesson2)) {
            send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());
            Thread.sleep(5);
        }

        send(get(BASE), ada)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.items[0].postSlug").value(lesson2.slug()))
                .andExpect(jsonPath("$.items[1].postSlug").value(alone.slug()))
                .andExpect(jsonPath("$.items[2].postId").value(lesson1.id().toString()))
                .andExpect(jsonPath("$.items[2].readAt").isNotEmpty());
        send(get(BASE).param("seriesSlug", seriesSlug), ada)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].postSlug").value(lesson2.slug()))
                .andExpect(jsonPath("$.items[1].postSlug").value(lesson1.slug()));
        send(get(BASE).param("postId", alone.id().toString()), ada)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].postSlug").value(alone.slug()));
        send(get(BASE).param("page", "1").param("size", "2"), ada)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].postSlug").value(lesson1.slug()));
    }

    @Test
    void listMyReadingProgress_unpublishedLater_isHiddenAndStoredUntilPublishedAgain() throws Exception {
        var post = storePost("stops", "PUBLISHED");
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());

        setStatus(post, "UNPUBLISHED");
        send(get(BASE).param("postId", post.id().toString()), ada)
                .andExpect(jsonPath("$.total").value(0));
        assertThat(rowsOf(ada)).isEqualTo(1);
        setStatus(post, "PUBLISHED");

        send(get(BASE).param("postId", post.id().toString()), ada)
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void listMyReadingProgress_twoMembers_eachSeesOnlyTheirOwnRows() throws Exception {
        var mine = storePost("mine", "PUBLISHED");
        var theirs = storePost("theirs", "PUBLISHED");
        send(put(BASE + "/" + mine.id()), ada).andExpect(status().isNoContent());
        send(put(BASE + "/" + theirs.id()), bob).andExpect(status().isNoContent());

        send(get(BASE), ada)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].postSlug").value(mine.slug()));
        send(get(BASE).param("postId", theirs.id().toString()), ada)
                .andExpect(jsonPath("$.total").value(0));
        send(delete(BASE + "/" + theirs.id()), ada).andExpect(status().isNoContent());

        send(get(BASE), bob)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].postSlug").value(theirs.slug()));
    }

    @Test
    void listMyReadingProgress_badPaging_isValidationFailed() throws Exception {
        send(get(BASE).param("size", "101"), ada)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(BASE).param("page", "-1"), ada).andExpect(status().isBadRequest());
        send(get(BASE).param("size", "0"), ada).andExpect(status().isBadRequest());
    }

    @Test
    void listMyReadingProgress_unknownSeries_isNotFound() throws Exception {
        send(get(BASE).param("seriesSlug", "no-such-series-" + tag), ada)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void everyEndpoint_withoutToken_isUnauthenticated() throws Exception {
        var post = storePost("stops", "PUBLISHED");

        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(put(BASE + "/" + post.id())).andExpect(status().isUnauthorized());
        mvc.perform(delete(BASE + "/" + post.id())).andExpect(status().isUnauthorized());
    }

    // export and content.account-deletion

    @Test
    void exporter_listsTheMembersRowsBySlug() throws Exception {
        var post = storePost("export", "PUBLISHED");
        var other = storePost("other", "PUBLISHED");
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());
        send(put(BASE + "/" + other.id()), bob).andExpect(status().isNoContent());

        var data = (Map<?, ?>) exporter.export(ada).data();

        assertThat((List<?>) data.get("reading_progress"))
                .singleElement()
                .isInstanceOfSatisfying(ReadingProgressExport.ExportedReadingProgress.class, row -> {
                    assertThat(row.postSlug()).isEqualTo(post.slug());
                    assertThat(row.readAt()).isEqualTo(readAt(ada, post));
                });
        assertThat(mapper.writeValueAsString(data)).contains("\"reading_progress\"", "\"postSlug\"", post.slug());
    }

    @Test
    void accountDeletion_deletesTheMembersRows_once() throws Exception {
        var post = storePost("deleted", "PUBLISHED");
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent());
        send(put(BASE + "/" + post.id()), bob).andExpect(status().isNoContent());
        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);

        events.deliverTo(PostAccountDeletion.NAME, event);
        send(put(BASE + "/" + post.id()), ada).andExpect(status().isNoContent()); // the inbox row blocks a rerun
        events.deliverTo(PostAccountDeletion.NAME, event);

        assertThat(rowsOf(ada)).isEqualTo(1);
        assertThat(rowsOf(bob)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.inbox_events WHERE event_id = ? AND subscriber = ?",
                        Integer.class,
                        event.eventId(),
                        PostAccountDeletion.NAME))
                .isEqualTo(1);
    }
}
