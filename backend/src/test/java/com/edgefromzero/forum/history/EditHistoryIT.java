package com.edgefromzero.forum.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * FRM-09 against PostgreSQL (skipped without Docker): revisions written by late edits of a first post and of a Reply in the
 * edit's transaction, the "edited" marker in the public reads, the two history endpoints with their access cases, a
 * moderator edit, a deleted Reply and two concurrent edits.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class EditHistoryIT extends PostgresTestBase {

    private static final String TITLE = "How much do you risk per trade";
    private static final String BODY = "<p>A question</p>";
    private static final String REPLY = "<p>I risk 1 % per trade.</p>";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private UUID category;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        category = category("h-" + UUID.randomUUID().toString().substring(0, 8));
        thread = read(send(
                                post("/api/v1/forum/threads"),
                                member(ada),
                                mapper.createObjectNode()
                                        .put("categoryId", category.toString())
                                        .put("title", TITLE)
                                        .put("bodyHtml", BODY))
                        .andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    // --- fixtures

    private UUID account(String prefix, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                now);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private UUID category(String slug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                id,
                now,
                now,
                slug,
                "Cat " + slug);
        return id;
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String threadPath() {
        return "/api/v1/forum/threads/" + thread;
    }

    private UUID threadId() {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, thread);
    }

    /** Moves the Thread's creation {@code age} into the past, as if it had been posted then. */
    private void ageThread(Duration age) {
        jdbc.update(
                "UPDATE forum.threads SET created_at = ? WHERE number = ?",
                Timestamp.from(clock.instant().minus(age)),
                thread);
    }

    private int postReply(UUID author) throws Exception {
        return read(send(
                                post(threadPath() + "/replies"),
                                member(author),
                                mapper.createObjectNode().put("bodyHtml", REPLY))
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
    }

    private void ageReply(int number, Duration age) {
        jdbc.update(
                "UPDATE forum.replies SET created_at = ? WHERE thread_id = ? AND number = ?",
                Timestamp.from(clock.instant().minus(age)),
                threadId(),
                number);
    }

    private ResultActions editThread(String token, String title, String body, long version) throws Exception {
        return send(
                put(threadPath()),
                token,
                mapper.createObjectNode()
                        .put("title", title)
                        .put("bodyHtml", body)
                        .put("version", version));
    }

    private ResultActions editReply(String token, int number, String body, long version) throws Exception {
        return send(
                put(threadPath() + "/replies/" + number),
                token,
                mapper.createObjectNode().put("bodyHtml", body).put("version", version));
    }

    private int revisions() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM forum.reply_revisions WHERE thread_id = ?", Integer.class, threadId());
    }

    // --- GET /api/v1/forum/threads/{number}/revisions

    @Test
    void listThreadRevisions_afterLateEdits_isNewestFirstWithEditorsAndMarker() throws Exception {
        editThread(member(ada), TITLE + " fixed", BODY, 0).andExpect(status().isOk());
        assertThat(revisions()).isZero();
        ageThread(Duration.ofMinutes(6));

        editThread(member(ada), TITLE + " second", "<p>Second</p>", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editedAt").isNotEmpty());
        editThread(moderator(), TITLE + " third", "<p>Third</p>", 2).andExpect(status().isOk());

        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editedAt").isNotEmpty())
                .andExpect(jsonPath("$.bodyHtml").value("<p>Third</p>"));
        send(get(threadPath() + "/revisions"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items[0].revision").value(2))
                .andExpect(jsonPath("$.items[0].title").value(TITLE + " second"))
                .andExpect(jsonPath("$.items[0].bodyHtml").value("<p>Second</p>"))
                .andExpect(jsonPath("$.items[0].editedBy.id").value(moderator.toString()))
                .andExpect(jsonPath("$.items[0].editedAt").isNotEmpty())
                .andExpect(jsonPath("$.items[1].revision").value(1))
                .andExpect(jsonPath("$.items[1].title").value(TITLE + " fixed"))
                .andExpect(jsonPath("$.items[1].bodyHtml").value(BODY))
                .andExpect(jsonPath("$.items[1].editedBy.id").value(ada.toString()));
        send(get(threadPath() + "/revisions").param("page", "1").param("size", "1"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].revision").value(1));
        var row = jdbc.queryForMap(
                "SELECT reply_id, edited_by, created_by FROM forum.reply_revisions WHERE thread_id = ? AND revision = 2",
                threadId());
        assertThat(row.get("reply_id")).isNull();
        assertThat(row.get("edited_by")).isEqualTo(moderator);
        assertThat(row.get("created_by")).isEqualTo(moderator.toString());
    }

    @Test
    void listThreadRevisions_badPaging_isValidationFailed() throws Exception {
        send(get(threadPath() + "/revisions").param("size", "51"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(threadPath() + "/revisions").param("page", "-1"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void listThreadRevisions_anotherMemberUnknownOrGuest_isNotFoundOrUnauthorized() throws Exception {
        send(get(threadPath() + "/revisions"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(get("/api/v1/forum/threads/999999999/revisions"), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(get(threadPath() + "/revisions"), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void editThread_staleVersion_isConflictAndKeepsNoRevision() throws Exception {
        ageThread(Duration.ofMinutes(6));

        editThread(member(ada), TITLE + " second", BODY, 7)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(revisions()).isZero();
    }

    @Test
    void editThread_twoConcurrentLateEdits_keepTwoRevisionsWithDistinctNumbers() throws Exception {
        ageThread(Duration.ofMinutes(6));
        var ready = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (var token : List.of(member(ada), moderator())) {
                calls.add(() -> {
                    ready.await();
                    for (var attempt = 0; attempt < 20; attempt++) {
                        var version = read(send(get("/api/v1/public/forum/threads/" + thread), null, null))
                                .get("version")
                                .asLong();
                        var status = editThread(token, TITLE + " by " + token.hashCode(), BODY, version)
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        if (status == 200) {
                            return attempt;
                        }
                    }
                    throw new IllegalStateException("no edit went through");
                });
            }
            var futures = new ArrayList<Future<Integer>>();
            for (var call : calls) {
                futures.add(pool.submit(call));
            }
            ready.countDown();
            for (var future : futures) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForList(
                        "SELECT revision FROM forum.reply_revisions WHERE thread_id = ? AND reply_id IS NULL"
                                + " ORDER BY revision",
                        Integer.class,
                        threadId()))
                .containsExactly(1, 2);
    }

    // --- GET /api/v1/forum/threads/{number}/replies/{replyNumber}/revisions

    @Test
    void listReplyRevisions_afterAnAuthorAndAModeratorEdit_isListed() throws Exception {
        var number = postReply(bob);
        editReply(member(bob), number, "<p>Within five minutes</p>", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editedAt").isEmpty());
        ageReply(number, Duration.ofMinutes(6));
        editReply(member(bob), number, "<p>Late edit</p>", 1).andExpect(status().isOk());
        ageReply(number, Duration.ofDays(2));

        editReply(moderator(), number, "<p>Moderated</p>", 2).andExpect(status().isOk());

        send(get("/api/v1/public/forum/threads/" + thread + "/replies"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].editedAt").isNotEmpty());
        send(get(threadPath() + "/replies/" + number + "/revisions"), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].revision").value(2))
                .andExpect(jsonPath("$.items[0].title").isEmpty())
                .andExpect(jsonPath("$.items[0].bodyHtml").value("<p>Late edit</p>"))
                .andExpect(jsonPath("$.items[0].editedBy.id").value(moderator.toString()))
                .andExpect(jsonPath("$.items[1].bodyHtml").value("<p>Within five minutes</p>"))
                .andExpect(jsonPath("$.items[1].editedBy.id").value(bob.toString()));
        send(get(threadPath() + "/replies/" + number + "/revisions"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        send(get(threadPath() + "/revisions"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void listReplyRevisions_badPaging_isValidationFailed() throws Exception {
        var number = postReply(bob);

        send(get(threadPath() + "/replies/" + number + "/revisions").param("size", "0"), member(bob), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void listReplyRevisions_anotherMemberUnknownOrGuest_isNotFoundOrUnauthorized() throws Exception {
        var number = postReply(bob);

        send(get(threadPath() + "/replies/" + number + "/revisions"), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(get(threadPath() + "/replies/99/revisions"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(get("/api/v1/forum/threads/999999999/replies/1/revisions"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(get(threadPath() + "/replies/" + number + "/revisions"), null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteOwnReply_deletesItsRevisions_andItsHistoryIsNotFound() throws Exception {
        var number = postReply(bob);
        var other = postReply(bob);
        ageReply(number, Duration.ofMinutes(6));
        ageReply(other, Duration.ofMinutes(6));
        editReply(member(bob), number, "<p>Late edit</p>", 0).andExpect(status().isOk());
        editReply(member(bob), other, "<p>Late edit</p>", 0).andExpect(status().isOk());
        assertThat(revisions()).isEqualTo(2);

        send(delete(threadPath() + "/replies/" + number), member(bob), null).andExpect(status().isNoContent());

        assertThat(revisions()).isEqualTo(1);
        send(get(threadPath() + "/replies/" + number + "/revisions"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(get(threadPath() + "/replies/" + number + "/revisions"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
    }

    @Test
    void listReplyRevisions_hiddenReply_keepsItsHistory() throws Exception {
        var number = postReply(bob);
        ageReply(number, Duration.ofMinutes(6));
        editReply(member(bob), number, "<p>Late edit</p>", 0).andExpect(status().isOk());
        jdbc.update(
                "UPDATE forum.replies SET status = 'HIDDEN' WHERE thread_id = ? AND number = ?", threadId(), number);

        send(get(threadPath() + "/replies/" + number + "/revisions"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
    }
}
