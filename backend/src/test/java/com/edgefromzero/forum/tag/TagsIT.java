package com.edgefromzero.forum.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.forum.tag.application.TagSlugTakenException;
import com.edgefromzero.forum.tag.application.TagStore;
import com.edgefromzero.forum.tag.domain.Tag;
import com.edgefromzero.forum.tag.domain.TagName;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
 * FRM-02 against PostgreSQL (skipped without Docker): the four Tag endpoints with their cases, MFA, the Slug constraint
 * under concurrency, the audit entries in the forum outbox, the Tags of a Thread on start and edit, the cascade of a
 * deletion and the {@code tag} filter of the Thread list.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class TagsIT extends PostgresTestBase {

    private static final String PUBLIC = "/api/v1/public/forum/tags";
    private static final String ADMIN = "/api/v1/admin/forum/tags";
    private static final String THREADS = "/api/v1/forum/threads";
    private static final String PUBLIC_THREADS = "/api/v1/public/forum/threads";
    private static final String BODY = "<p>How much do you risk per trade?</p>";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TagStore store;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private String suffix;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private UUID category;
    private String categorySlug;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        categorySlug = "c-" + suffix;
        category = category(categorySlug);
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
                        + " '#aabbcc', 'EVERYONE', FALSE)",
                id,
                now,
                now,
                slug,
                "Cat " + slug);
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

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private ObjectNode name(String name) {
        return mapper.createObjectNode().put("name", name);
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

    private JsonNode create(String name) throws Exception {
        return read(send(post(ADMIN), moderator(), name(name)).andExpect(status().isCreated()));
    }

    private UUID id(JsonNode tag) {
        return UUID.fromString(tag.get("id").asText());
    }

    private ObjectNode threadBody(String title, UUID... tagIds) {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", BODY);
        var ids = body.putArray("tagIds");
        for (var tagId : tagIds) {
            ids.add(tagId.toString());
        }
        return body;
    }

    private long start(UUID author, String title, UUID... tagIds) throws Exception {
        return read(send(post(THREADS), member(author), threadBody(title, tagIds))
                        .andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private ObjectNode editBody(String title, long version) {
        return mapper.createObjectNode()
                .put("title", title)
                .put("bodyHtml", BODY)
                .put("version", version);
    }

    private JsonNode listed(String slug) throws Exception {
        for (var tag : read(send(get(PUBLIC), null, null).andExpect(status().isOk()))) {
            if (tag.get("slug").asText().equals(slug)) {
                return tag;
            }
        }
        return null;
    }

    private List<JsonNode> auditPayloads(UUID id) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'targetId' = ? ORDER BY created_at, id",
                String.class,
                id.toString());
        var payloads = new ArrayList<JsonNode>();
        for (var row : rows) {
            payloads.add(mapper.readTree(row));
        }
        return payloads;
    }

    private List<String> tagSlugs(JsonNode node) {
        var slugs = new ArrayList<String>();
        node.get("tags").forEach(t -> slugs.add(t.get("slug").asText()));
        return slugs;
    }

    // --- the schema

    @Test
    void constraints_refuseRowsTheCodeWouldRefuse() {
        var now = Timestamp.from(clock.instant());
        var insert = "INSERT INTO forum.tags (id, created_at, updated_at, created_by, updated_by, slug, name)"
                + " VALUES (?, ?, ?, 'it', 'it', ?, ?)";

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "Bad Slug", "Name"))
                .hasMessageContaining("tags_slug_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "n-" + suffix, " x "))
                .hasMessageContaining("tags_name_chk");
    }

    @Test
    void insert_slugAlreadyStored_isSlugTakenThroughTheConstraint() {
        var name = TagName.of("Race " + suffix);
        store.insert(Tag.create(UUID.randomUUID(), name, clock.instant()), "it");

        assertThatThrownBy(() -> store.insert(Tag.create(UUID.randomUUID(), name, clock.instant()), "it"))
                .isInstanceOf(TagSlugTakenException.class);
    }

    // --- GET /api/v1/public/forum/tags

    @Test
    void listTags_guest_seesTagsByNameWithCountsOfVisibleThreadsOnly() throws Exception {
        var zulu = create("Zulu " + suffix);
        var alpha = create("Alpha " + suffix);
        start(ada, "A visible thread " + suffix, id(zulu), id(alpha));
        var hidden = start(ada, "A hidden thread " + suffix, id(zulu));
        var pending = start(ada, "A pending thread " + suffix, id(zulu));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", hidden);
        jdbc.update("UPDATE forum.threads SET status = 'PENDING_APPROVAL' WHERE number = ?", pending);

        var all = read(send(get(PUBLIC), null, null).andExpect(status().isOk()));

        var slugs = new ArrayList<String>();
        all.forEach(t -> slugs.add(t.get("slug").asText()));
        assertThat(slugs).containsSubsequence("alpha-" + suffix, "zulu-" + suffix);
        assertThat(listed("zulu-" + suffix).get("threadCount").asLong()).isEqualTo(1);
        assertThat(listed("alpha-" + suffix).get("name").asText()).isEqualTo("Alpha " + suffix);
    }

    // --- POST /api/v1/admin/forum/tags

    @Test
    void createTag_moderator_isStoredWithItsSlugAndAudited() throws Exception {
        var created = create("  Risk   Management " + suffix + " ");

        assertThat(created.get("name").asText()).isEqualTo("Risk Management " + suffix);
        assertThat(created.get("slug").asText()).isEqualTo("risk-management-" + suffix);
        assertThat(created.get("threadCount").asLong()).isZero();
        var row = jdbc.queryForMap("SELECT slug, created_by FROM forum.tags WHERE id = ?", id(created));
        assertThat(row.get("created_by")).isEqualTo(moderator.toString());
        var audit = auditPayloads(id(created));
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).get("action").asText()).isEqualTo("tag.created");
        assertThat(audit.get(0).get("targetType").asText()).isEqualTo("tag");
        assertThat(audit.get(0).get("after").get("slug").asText()).isEqualTo("risk-management-" + suffix);
        assertThat(audit.get(0).get("before").isNull()).isTrue();
    }

    @Test
    void createTag_brokenRules_areValidationFailed() throws Exception {
        var bodies = List.of(
                name("x"),
                name("x".repeat(31)),
                name("日本語"),
                mapper.createObjectNode(),
                mapper.createObjectNode().putNull("name"));
        for (var body : bodies) {
            send(post(ADMIN), moderator(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void createTag_memberGuestOrNoSecondFactor_isRefused() throws Exception {
        send(post(ADMIN), member(ada), name("Member " + suffix))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(
                        post(ADMIN),
                        "Bearer " + tokens.of(moderator, true, false, Role.MEMBER, Role.MODERATOR),
                        name("X " + suffix))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post(ADMIN), null, name("Guest " + suffix)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.tags WHERE slug LIKE ?", Integer.class, "%-" + suffix))
                .isZero();
    }

    @Test
    void createTag_nameWithATakenSlug_isTagSlugTaken() throws Exception {
        create("Risk " + suffix);

        send(post(ADMIN), moderator(), name("RISK! " + suffix))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAG_SLUG_TAKEN"));
    }

    @Test
    void createTag_sameSlugConcurrently_oneWinsTheOthersAreSlugTaken() throws Exception {
        var writers = 6;
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(writers);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < writers; i++) {
                var spelling = i % 2 == 0 ? "Race " + suffix : "race " + suffix;
                calls.add(() -> {
                    start.await();
                    return send(post(ADMIN), moderator(), name(spelling))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                });
            }
            var futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var future : futures) {
                statuses.add(future.get());
            }
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.tags WHERE slug = ?", Integer.class, "race-" + suffix))
                .isEqualTo(1);
    }

    // --- PUT /api/v1/admin/forum/tags/{id}

    @Test
    void renameTag_moderator_keepsTheSlugAndAuditsBeforeAndAfter() throws Exception {
        var created = create("Risk " + suffix);

        send(put(ADMIN + "/" + id(created)), moderator(), name("Position sizing " + suffix))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Position sizing " + suffix))
                .andExpect(jsonPath("$.slug").value("risk-" + suffix));

        var audit = auditPayloads(id(created));
        assertThat(audit).hasSize(2);
        assertThat(audit.get(1).get("action").asText()).isEqualTo("tag.renamed");
        assertThat(audit.get(1).get("before").get("name").asText()).isEqualTo("Risk " + suffix);
        assertThat(audit.get(1).get("after").get("name").asText()).isEqualTo("Position sizing " + suffix);
    }

    @Test
    void renameTag_brokenName_isValidationFailed_takenSlugIsConflict() throws Exception {
        var risk = create("Risk " + suffix);
        create("Psychology " + suffix);

        send(put(ADMIN + "/" + id(risk)), moderator(), name("x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(ADMIN + "/" + id(risk)), moderator(), name("psychology " + suffix))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TAG_SLUG_TAKEN"));
        assertThat(listed("risk-" + suffix).get("name").asText()).isEqualTo("Risk " + suffix);
    }

    @Test
    void renameTag_memberIsForbidden_unknownIsNotFound() throws Exception {
        var created = create("Risk " + suffix);

        send(put(ADMIN + "/" + id(created)), member(ada), name("Other " + suffix))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(put(ADMIN + "/" + UUID.randomUUID()), moderator(), name("Other " + suffix))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAG_NOT_FOUND"));
    }

    // --- DELETE /api/v1/admin/forum/tags/{id}

    @Test
    void deleteTag_moderator_removesItFromEveryThreadLeavesThreadsUnchangedAndAudits() throws Exception {
        var risk = create("Risk " + suffix);
        var other = create("Other " + suffix);
        var number = start(ada, "A tagged thread " + suffix, id(risk), id(other));
        var before =
                jdbc.queryForMap("SELECT version, updated_at, edited_at FROM forum.threads WHERE number = ?", number);

        send(delete(ADMIN + "/" + id(risk)), moderator(), null).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.thread_tags WHERE tag_id = ?", Integer.class, id(risk)))
                .isZero();
        assertThat(jdbc.queryForMap(
                        "SELECT version, updated_at, edited_at FROM forum.threads WHERE number = ?", number))
                .isEqualTo(before);
        assertThat(tagSlugs(read(send(get(PUBLIC_THREADS + "/" + number), null, null))))
                .containsExactly("other-" + suffix);
        var audit = auditPayloads(id(risk));
        assertThat(audit).hasSize(2);
        assertThat(audit.get(1).get("action").asText()).isEqualTo("tag.deleted");
        assertThat(audit.get(1).get("before").get("slug").asText()).isEqualTo("risk-" + suffix);
        assertThat(audit.get(1).get("after").isNull()).isTrue();
        send(delete(ADMIN + "/" + id(risk)), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAG_NOT_FOUND"));
    }

    @Test
    void deleteTag_member_isForbidden() throws Exception {
        var created = create("Keep " + suffix);

        send(delete(ADMIN + "/" + id(created)), member(ada), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(listed("keep-" + suffix)).isNotNull();
    }

    // --- tagIds on POST /api/v1/forum/threads and PUT /api/v1/forum/threads/{number}

    @Test
    void startThread_withTags_showsThemByNameOnThePageAndInTheList() throws Exception {
        var zulu = create("Zulu " + suffix);
        var alpha = create("Alpha " + suffix);

        var number = start(ada, "A thread with tags " + suffix, id(zulu), id(alpha));

        var view = read(send(get(PUBLIC_THREADS + "/" + number), null, null).andExpect(status().isOk()));
        assertThat(tagSlugs(view)).containsExactly("alpha-" + suffix, "zulu-" + suffix);
        assertThat(view.get("tags").get(0).get("name").asText()).isEqualTo("Alpha " + suffix);
        var page = read(send(get(PUBLIC_THREADS).param("category", categorySlug), null, null)
                .andExpect(status().isOk()));
        assertThat(tagSlugs(page.get("items").get(0))).containsExactly("alpha-" + suffix, "zulu-" + suffix);
    }

    @Test
    void startThread_fourRepeatedOrUnknownTags_isValidationFailedAndSavesNoThread() throws Exception {
        var a = id(create("Alpha " + suffix));
        var b = id(create("Bravo " + suffix));
        var c = id(create("Charlie " + suffix));
        var d = id(create("Delta " + suffix));

        for (var body : List.of(
                threadBody("Four tags thread " + suffix, a, b, c, d),
                threadBody("Repeated tag thread " + suffix, a, a),
                threadBody("Unknown tag thread " + suffix, a, UUID.randomUUID()))) {
            send(post(THREADS), member(ada), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.threads WHERE category_id = ?", Integer.class, category))
                .isZero();
    }

    @Test
    void startThread_mutedMemberWithTags_isMemberMuted() throws Exception {
        var a = id(create("Alpha " + suffix));
        mute(bob);

        send(post(THREADS), member(bob), threadBody("A muted member thread " + suffix, a))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
    }

    @Test
    void editThread_tagIdsReplaceTheSet_absentKeepsIt() throws Exception {
        var a = id(create("Alpha " + suffix));
        var b = id(create("Bravo " + suffix));
        var number = start(ada, "A thread to retag " + suffix, a);

        var replace = editBody("A thread to retag " + suffix, 0);
        replace.putArray("tagIds").add(b.toString());
        var replaced =
                read(send(put(THREADS + "/" + number), member(ada), replace).andExpect(status().isOk()));
        var kept = read(send(put(THREADS + "/" + number), member(ada), editBody("A retagged thread " + suffix, 1))
                .andExpect(status().isOk()));
        var clear = editBody("A retagged thread " + suffix, 2);
        clear.putArray("tagIds");
        var cleared = read(send(put(THREADS + "/" + number), member(ada), clear).andExpect(status().isOk()));

        assertThat(tagSlugs(replaced)).containsExactly("bravo-" + suffix);
        assertThat(tagSlugs(kept)).containsExactly("bravo-" + suffix);
        assertThat(tagSlugs(cleared)).isEmpty();
    }

    @Test
    void editThread_tagsOfAnotherMembersThread_isNotFound_tooManyIsValidationFailed() throws Exception {
        var a = id(create("Alpha " + suffix));
        var number = start(ada, "Ada's tagged thread " + suffix);

        var edit = editBody("Ada's tagged thread " + suffix, 0);
        edit.putArray("tagIds").add(a.toString());
        send(put(THREADS + "/" + number), member(bob), edit)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        var tooMany = editBody("Ada's tagged thread " + suffix, 0);
        var ids = tooMany.putArray("tagIds");
        for (int i = 0; i < 4; i++) {
            ids.add(UUID.randomUUID().toString());
        }
        send(put(THREADS + "/" + number), member(ada), tooMany)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.thread_tags tt JOIN forum.threads t ON t.id = tt.thread_id"
                                + " WHERE t.number = ?",
                        Integer.class,
                        number))
                .isZero();
    }

    @Test
    void editThread_afterTheWindow_isEditWindowClosedForTheAuthor() throws Exception {
        var a = id(create("Alpha " + suffix));
        var number = start(ada, "An old tagged thread " + suffix);
        var created = clock.instant().minus(Duration.ofHours(24)).minusSeconds(5);
        jdbc.update(
                "UPDATE forum.threads SET created_at = ?, last_reply_at = ? WHERE number = ?",
                Timestamp.from(created),
                Timestamp.from(created),
                number);

        var edit = editBody("An old tagged thread " + suffix, 0);
        edit.putArray("tagIds").add(a.toString());
        send(put(THREADS + "/" + number), member(ada), edit)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EDIT_WINDOW_CLOSED"));
    }

    // --- GET /api/v1/public/forum/threads?tag=

    @Test
    void listThreads_byTag_combinesWithCategoryAndSortAndHidesHiddenThreads() throws Exception {
        // FRM-14: trust level 3 has no daily thread limit, so the four threads are all stored.
        jdbc.update("UPDATE identity.users SET trust_level = 3 WHERE id = ?", ada);
        var risk = id(create("Risk " + suffix));
        var other = id(create("Other " + suffix));
        var otherCategory = category("o-" + suffix);
        var first = start(ada, "First risk thread " + suffix, risk);
        start(ada, "An untagged thread " + suffix, other);
        var elsewhere = read(send(
                                post(THREADS),
                                member(ada),
                                threadBody("Risk thread elsewhere " + suffix, risk)
                                        .put("categoryId", otherCategory.toString()))
                        .andExpect(status().isCreated()))
                .get("number")
                .asLong();
        var hidden = start(ada, "Hidden risk thread " + suffix, risk);
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", hidden);
        jdbc.update("UPDATE forum.threads SET reply_count = 1 WHERE number = ?", first);

        var everywhere = read(send(get(PUBLIC_THREADS).param("tag", "risk-" + suffix), null, null)
                .andExpect(status().isOk()));
        var inCategory = read(send(
                        get(PUBLIC_THREADS)
                                .param("tag", "risk-" + suffix)
                                .param("category", categorySlug)
                                .param("sort", "latest"),
                        null,
                        null)
                .andExpect(status().isOk()));
        var unanswered =
                read(send(get(PUBLIC_THREADS).param("tag", "risk-" + suffix).param("sort", "unanswered"), null, null)
                        .andExpect(status().isOk()));

        var numbers = new ArrayList<Long>();
        everywhere.get("items").forEach(item -> numbers.add(item.get("number").asLong()));
        assertThat(numbers).containsExactly(elsewhere, first);
        assertThat(everywhere.get("total").asLong()).isEqualTo(2);
        assertThat(inCategory.get("items")).hasSize(1);
        assertThat(inCategory.get("items").get(0).get("number").asLong()).isEqualTo(first);
        assertThat(unanswered.get("items")).hasSize(1);
        assertThat(unanswered.get("items").get(0).get("number").asLong()).isEqualTo(elsewhere);
    }

    @Test
    void listThreads_unknownTag_isTagNotFound_knownTagWithoutThreadIsEmpty_badPagingIsValidationFailed()
            throws Exception {
        create("Unused " + suffix);

        send(get(PUBLIC_THREADS).param("tag", "nope-" + suffix), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAG_NOT_FOUND"));
        send(get(PUBLIC_THREADS).param("tag", "unused-" + suffix), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.total").value(0));
        send(get(PUBLIC_THREADS).param("tag", "unused-" + suffix).param("size", "0"), null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
