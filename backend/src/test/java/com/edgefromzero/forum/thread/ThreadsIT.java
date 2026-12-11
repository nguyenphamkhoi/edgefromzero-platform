package com.edgefromzero.forum.thread;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * FRM-03 against PostgreSQL (skipped without Docker): the five endpoints with their cases, the Mute read through
 * {@code MemberDirectory}, staff-only Categories, the edit window, sanitizing, numbers under concurrency, the view ping,
 * the Category hand-over (counts, latest, {@code CATEGORY_NOT_EMPTY}), {@code ThreadDirectory}, the exporter and the
 * account-deletion subscriber.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ThreadsIT extends PostgresTestBase {

    private static final String MEMBER = "/api/v1/forum/threads";
    private static final String PUBLIC = "/api/v1/public/forum/threads";
    private static final String CATEGORIES = "/api/v1/public/forum/categories";
    private static final String ADMIN_CATEGORIES = "/api/v1/admin/forum/categories";
    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0";
    private static final String BODY = "<p>How much do you <strong>risk</strong> per trade?</p>";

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
    private ThreadDirectory directory;

    @Autowired
    private ForumDataExporter exporter;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private UUID admin;
    private String tag;
    private UUID category;
    private String categorySlug;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
        categorySlug = "c-" + tag;
        category = category(categorySlug, "EVERYONE", false);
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

    private UUID category(String slug, String whoCanStart, boolean qaMode) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', ?, ?)",
                id,
                now,
                now,
                slug,
                "Cat " + slug.substring(0, Math.min(slug.length(), 40)),
                whoCanStart,
                qaMode);
        return id;
    }

    private void mute(UUID user) {
        var now = clock.instant();
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE', 'Spam', ?, 'it')",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                user,
                Timestamp.from(now.plus(Duration.ofDays(1))));
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String unverified(UUID id) {
        return "Bearer " + tokens.of(id, false, false, Role.MEMBER);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ObjectNode startBody(UUID categoryId, String title, String bodyHtml) {
        var body = mapper.createObjectNode().put("title", title).put("bodyHtml", bodyHtml);
        if (categoryId != null) {
            body.put("categoryId", categoryId.toString());
        }
        return body;
    }

    private ObjectNode editBody(String title, String bodyHtml, long version) {
        return mapper.createObjectNode()
                .put("title", title)
                .put("bodyHtml", bodyHtml)
                .put("version", version);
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

    private JsonNode start(UUID author, String title) throws Exception {
        return read(send(post(MEMBER), member(author), startBody(category, title, BODY))
                .andExpect(status().isCreated()));
    }

    private long number(JsonNode started) {
        return started.get("number").asLong();
    }

    // --- POST /api/v1/forum/threads

    @Test
    void startThread_verifiedMember_isCreatedVisibleAndReadable() throws Exception {
        var started = start(ada, "How much do you risk " + tag);

        assertThat(started.get("slug").asText()).isEqualTo("how-much-do-you-risk-" + tag);
        send(get(PUBLIC + "/" + number(started)), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("How much do you risk " + tag))
                .andExpect(jsonPath("$.bodyHtml").value(BODY))
                .andExpect(jsonPath("$.category.slug").value(categorySlug))
                .andExpect(jsonPath("$.author.id").value(ada.toString()))
                .andExpect(jsonPath("$.author.trustLevel").value(0))
                .andExpect(jsonPath("$.editedAt").isEmpty())
                .andExpect(jsonPath("$.pinned").value("NONE"))
                .andExpect(jsonPath("$.replyCount").value(0))
                .andExpect(jsonPath("$.viewCount").value(0))
                .andExpect(jsonPath("$.solved").value(false))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(jdbc.queryForObject(
                        "SELECT last_reply_at = created_at FROM forum.threads WHERE number = ?",
                        Boolean.class,
                        number(started)))
                .isTrue();
    }

    @Test
    void startThread_xssInTitleAndBody_isStoredSafe() throws Exception {
        var started = read(send(
                        post(MEMBER),
                        member(ada),
                        startBody(
                                category,
                                "<script>alert(1)</script> " + tag,
                                "<p onclick=\"x()\">Hi <a href=\"javascript:alert(1)\">x</a>"
                                        + " <a href=\"https://example.com\">ok</a></p><script>alert(1)</script>"))
                .andExpect(status().isCreated()));

        var row = jdbc.queryForMap(
                "SELECT title, first_body_html, first_body_text FROM forum.threads WHERE number = ?", number(started));
        assertThat(row.get("title")).isEqualTo("<script>alert(1)</script> " + tag);
        assertThat((String) row.get("first_body_html"))
                .doesNotContain("<script")
                .doesNotContain("onclick")
                .doesNotContain("javascript:")
                .contains("rel=\"noopener noreferrer nofollow ugc\"");
        assertThat(row.get("first_body_text")).isEqualTo("Hi x ok");
    }

    @Test
    void startThread_invalidFields_isValidationFailed() throws Exception {
        send(post(MEMBER), member(ada), startBody(category, "too short", BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(MEMBER), member(ada), startBody(null, "A long enough title", BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(MEMBER), member(ada), startBody(category, "A long enough title", "<p> </p>"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void startThread_guestUnverifiedOrMuted_isRefused() throws Exception {
        send(post(MEMBER), null, startBody(category, "A long enough title", BODY))
                .andExpect(status().isUnauthorized());
        send(post(MEMBER), unverified(ada), startBody(category, "A long enough title", BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mute(bob);
        send(post(MEMBER), member(bob), startBody(category, "A long enough title", BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.threads WHERE category_id = ?", Long.class, category))
                .isZero();
    }

    @Test
    void startThread_unknownCategory_isCategoryNotFound() throws Exception {
        send(post(MEMBER), member(ada), startBody(UUID.randomUUID(), "A long enough title", BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void startThread_staffOnlyCategory_refusesMembersAndAcceptsModerators() throws Exception {
        var news = category("n-" + tag, "STAFF", false);

        send(post(MEMBER), member(ada), startBody(news, "An announcement here", BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CATEGORY_STAFF_ONLY"));
        send(post(MEMBER), moderator(), startBody(news, "An announcement here", BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void startThread_concurrentCreates_getDistinctNumbers() throws Exception {
        int writers = 8;
        // FRM-14: trust level 3 has no daily thread limit, so the eight creates are all stored.
        jdbc.update("UPDATE identity.users SET trust_level = 3 WHERE id = ?", ada);
        var pool = Executors.newFixedThreadPool(writers);
        var ready = new CountDownLatch(1);
        try {
            var calls = new ArrayList<Callable<Long>>();
            for (int i = 0; i < writers; i++) {
                var title = "Concurrent thread " + i + " " + tag;
                calls.add(() -> {
                    ready.await();
                    return number(start(ada, title));
                });
            }
            var futures = new ArrayList<java.util.concurrent.Future<Long>>();
            for (var call : calls) {
                futures.add(pool.submit(call));
            }
            ready.countDown();
            var numbers = new HashSet<Long>();
            for (var future : futures) {
                numbers.add(future.get());
            }
            assertThat(numbers).hasSize(writers);
        } finally {
            pool.shutdownNow();
        }
    }

    // --- PUT /api/v1/forum/threads/{number}

    @Test
    void editThread_authorInWindow_isEditedWithNewSlug_noMarkerWithinFiveMinutes() throws Exception {
        var number = number(start(ada, "The original title " + tag));

        send(put(MEMBER + "/" + number), member(ada), editBody("The edited title " + tag, "<p>New</p>", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("The edited title " + tag))
                .andExpect(jsonPath("$.slug").value("the-edited-title-" + tag))
                .andExpect(jsonPath("$.bodyHtml").value("<p>New</p>"))
                .andExpect(jsonPath("$.editedAt").isEmpty())
                .andExpect(jsonPath("$.version").value(1));
        assertThat(jdbc.queryForObject(
                        "SELECT search_vector @@ to_tsquery('english', 'edited') FROM forum.threads WHERE number = ?",
                        Boolean.class,
                        number))
                .isTrue();
    }

    @Test
    void editThread_invalidFields_isValidationFailed() throws Exception {
        var number = number(start(ada, "The original title " + tag));

        send(put(MEMBER + "/" + number), member(ada), editBody("short", BODY, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(MEMBER + "/" + number), member(ada), mapper.createObjectNode().put("title", "A long enough title"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void editThread_anotherMember_isThreadNotFound_unknownNumberToo() throws Exception {
        var number = number(start(ada, "The original title " + tag));

        send(put(MEMBER + "/" + number), member(bob), editBody("The edited title " + tag, BODY, 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(put(MEMBER + "/999999999"), member(bob), editBody("The edited title " + tag, BODY, 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void editThread_afterTheWindow_isClosedForTheAuthorButNotForAModerator() throws Exception {
        var number = number(start(ada, "The original title " + tag));
        var created = clock.instant().minus(Duration.ofHours(24)).minusSeconds(5);
        jdbc.update(
                "UPDATE forum.threads SET created_at = ?, last_reply_at = ? WHERE number = ?",
                Timestamp.from(created),
                Timestamp.from(created),
                number);

        send(put(MEMBER + "/" + number), member(ada), editBody("The edited title " + tag, BODY, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EDIT_WINDOW_CLOSED"));
        send(put(MEMBER + "/" + number), moderator(), editBody("Moderated title " + tag, BODY, 0))
                .andExpect(status().isOk());

        var audit = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'action' = 'thread.edited' AND payload ->> 'actorId' = ?",
                String.class,
                moderator.toString());
        assertThat(audit).hasSize(1);
        var payload = mapper.readTree(audit.get(0));
        assertThat(payload.get("targetType").asText()).isEqualTo("thread");
        assertThat(payload.get("after").get("number").asLong()).isEqualTo(number);
        assertThat(audit.get(0)).doesNotContain("Moderated title");
        assertThat(jdbc.queryForObject(
                        "SELECT last_reply_at = created_at FROM forum.threads WHERE number = ?", Boolean.class, number))
                .isTrue();
    }

    @Test
    void editThread_staleVersion_isConflict_andMutedAuthorIsRefused() throws Exception {
        var number = number(start(ada, "The original title " + tag));
        send(put(MEMBER + "/" + number), member(ada), editBody("The edited title " + tag, BODY, 0))
                .andExpect(status().isOk());

        send(put(MEMBER + "/" + number), member(ada), editBody("Edited again here " + tag, BODY, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mute(ada);
        send(put(MEMBER + "/" + number), member(ada), editBody("Edited again here " + tag, BODY, 1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
    }

    // --- GET /api/v1/public/forum/threads and /{number}

    @Test
    void listThreads_latestAndUnanswered_byCategory() throws Exception {
        var first = number(start(ada, "First thread here " + tag));
        var second = number(start(bob, "Second thread here " + tag));
        jdbc.update("UPDATE forum.threads SET reply_count = 2 WHERE number = ?", second);
        var hidden = number(start(bob, "Hidden thread here " + tag));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", hidden);

        send(get(PUBLIC).param("category", categorySlug), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items[0].number").value(second))
                .andExpect(jsonPath("$.items[0].replyCount").value(2))
                .andExpect(jsonPath("$.items[1].number").value(first))
                .andExpect(jsonPath("$.items[1].author.id").value(ada.toString()))
                .andExpect(jsonPath("$.items[1].category.slug").value(categorySlug));
        send(get(PUBLIC).param("category", categorySlug).param("sort", "unanswered"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].number").value(first));
        send(get(PUBLIC + "/" + hidden), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void listThreads_qaCategory_unansweredKeepsRepliedThreadsWithoutAcceptedAnswer() throws Exception {
        var qa = category("q-" + tag, "EVERYONE", true);
        var started = read(send(post(MEMBER), member(ada), startBody(qa, "A question with replies", BODY))
                .andExpect(status().isCreated()));
        jdbc.update("UPDATE forum.threads SET reply_count = 3 WHERE number = ?", number(started));

        send(get(PUBLIC).param("category", "q-" + tag).param("sort", "unanswered"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].category.qaMode").value(true));
    }

    @Test
    void listThreads_unknownSortOrPeriodOrBadPaging_isValidationFailed_unknownCategoryNotFound() throws Exception {
        send(get(PUBLIC).param("sort", "oldest"), null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(PUBLIC).param("sort", "top").param("period", "decade"), null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(PUBLIC).param("size", "51"), null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(PUBLIC).param("category", "none-" + tag), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void getThread_deletedAuthorOrUnknown_isWithoutAuthorOr404() throws Exception {
        var number = number(start(ada, "A thread of a gone member " + tag));
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", ada);

        send(get(PUBLIC + "/" + number), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author").isEmpty());
        send(get(PUBLIC + "/999999999"), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    // --- POST /api/v1/public/forum/threads/{number}/views

    @Test
    void pingThreadView_browserCountsBotsDoNot_unknownIs404() throws Exception {
        var number = number(start(ada, "A thread to view " + tag));

        send(post(PUBLIC + "/" + number + "/views").header(HttpHeaders.USER_AGENT, BROWSER), null, null)
                .andExpect(status().isNoContent());
        send(post(PUBLIC + "/" + number + "/views").header(HttpHeaders.USER_AGENT, BROWSER), null, null)
                .andExpect(status().isNoContent());
        send(post(PUBLIC + "/" + number + "/views").header(HttpHeaders.USER_AGENT, "Googlebot/2.1"), null, null)
                .andExpect(status().isNoContent());
        send(post(PUBLIC + "/" + number + "/views"), null, null).andExpect(status().isNoContent());

        send(get(PUBLIC + "/" + number), null, null)
                .andExpect(jsonPath("$.viewCount").value(2));
        send(post(PUBLIC + "/999999999/views").header(HttpHeaders.USER_AGENT, BROWSER), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void pingThreadView_concurrentPings_allCount() throws Exception {
        var number = number(start(ada, "A thread viewed at once " + tag));
        int pings = 10;
        var pool = Executors.newFixedThreadPool(pings);
        var ready = new CountDownLatch(1);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < pings; i++) {
                futures.add(pool.submit(() -> {
                    ready.await();
                    return send(
                                    post(PUBLIC + "/" + number + "/views").header(HttpHeaders.USER_AGENT, BROWSER),
                                    null,
                                    null)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            ready.countDown();
            for (var future : futures) {
                assertThat(future.get()).isEqualTo(204);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT view_count FROM forum.threads WHERE number = ?", Long.class, number))
                .isEqualTo(pings);
    }

    // --- the Category hand-over from FRM-01

    @Test
    void categories_countVisibleThreadsAndLatest_andRefuseDeletingANonEmptyCategory() throws Exception {
        start(ada, "Older thread here " + tag);
        var newer = start(bob, "Newer thread here " + tag);
        var hidden = number(start(bob, "Hidden thread here " + tag));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", hidden);

        var listed = read(send(get(CATEGORIES), null, null).andExpect(status().isOk()));
        JsonNode mine = null;
        for (var c : listed) {
            if (c.get("slug").asText().equals(categorySlug)) {
                mine = c;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("threadCount").asLong()).isEqualTo(2);
        assertThat(mine.get("latest").get("number").asLong()).isEqualTo(number(newer));
        assertThat(mine.get("latest").get("title").asText()).isEqualTo("Newer thread here " + tag);

        send(delete(ADMIN_CATEGORIES + "/" + category), admin(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_EMPTY"));
        var empty = category("e-" + tag, "EVERYONE", false);
        send(delete(ADMIN_CATEGORIES + "/" + empty), admin(), null).andExpect(status().isNoContent());
    }

    // --- ThreadDirectory, the exporter and forum.account-deletion

    @Test
    void threadDirectory_visibleOnly_byNumberAndId() throws Exception {
        var number = number(start(ada, "A directory thread " + tag));
        var id = jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);

        var summary = directory.byNumber(number).orElseThrow();
        assertThat(summary.id()).isEqualTo(id);
        assertThat(summary.slug()).isEqualTo("a-directory-thread-" + tag);
        assertThat(summary.excerpt()).isEqualTo("How much do you risk per trade?");
        assertThat(summary.categorySlug()).isEqualTo(categorySlug);
        assertThat(directory.byId(id)).contains(summary);

        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", number);
        assertThat(directory.byNumber(number)).isEmpty();
        assertThat(directory.byId(id)).isEmpty();
    }

    @Test
    void exporter_listsTheMembersThreads() throws Exception {
        var number = number(start(ada, "An exported thread " + tag));
        start(bob, "Not exported thread " + tag);

        var data = (Map<?, ?>) exporter.export(ada).data();

        @SuppressWarnings("unchecked")
        var threads = (List<ThreadStore.ExportedThread>) data.get("threads");
        assertThat(threads).hasSize(1);
        assertThat(threads.get(0).number()).isEqualTo(number);
        assertThat(threads.get(0).category()).isEqualTo(categorySlug);
        assertThat(threads.get(0).bodyText()).isEqualTo("How much do you risk per trade?");
    }

    @Test
    void accountDeletion_keepsTheThreads_once() throws Exception {
        var number = number(start(ada, "A thread that stays " + tag));
        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject("SELECT author_id FROM forum.threads WHERE number = ?", UUID.class, number))
                .isEqualTo(ada);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.inbox_events WHERE event_id = ? AND subscriber = ?",
                        Integer.class,
                        event.eventId(),
                        ForumAccountDeletion.NAME))
                .isEqualTo(1);
    }
}
