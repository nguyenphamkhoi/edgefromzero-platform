package com.edgefromzero.forum.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.subscription.application.ForumSettings;
import com.edgefromzero.forum.subscription.application.SubscriptionStore;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FRM-10 slice A against PostgreSQL (skipped without Docker): the thread, category and settings endpoints with their
 * cases, Auto-watch on a new Thread and Reply, the exact {@code recipientIds} of {@code forum.reply.created},
 * {@code Subscriptions.watch} (the hand-over to CMS-08), the export and the account deletion.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SubscriptionsIT extends PostgresTestBase {

    private static final String SETTINGS = "/api/v1/me/forum-settings";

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
    private ForumDataExporter exporter;

    @Autowired
    private Subscriptions subscriptions;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private String tag;
    private String categorySlug;
    private UUID category;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada");
        bob = account("bob");
        categorySlug = "c-" + tag;
        category = category(categorySlug);
        thread = startThread(ada, "How much do you risk " + tag);
    }

    // --- fixtures

    private UUID account(String prefix) {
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
        jdbc.update(
                "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                id,
                Role.MEMBER.name(),
                now);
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

    private long startThread(UUID author, String title) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", "<p>A question</p>");
        return read(send(post("/api/v1/forum/threads"), member(author), body).andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private int reply(UUID author) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>I risk 1 %.</p>");
        return read(send(post("/api/v1/forum/threads/" + thread + "/replies"), member(author), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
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

    private String threadPath(long number) {
        return "/api/v1/forum/threads/" + number + "/subscription";
    }

    private static String categoryPath(String slug) {
        return "/api/v1/forum/categories/" + slug + "/subscription";
    }

    private JsonNode level(String level) {
        return mapper.createObjectNode().put("level", level);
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

    private UUID threadId() {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, thread);
    }

    private String levelOf(UUID user, String type, UUID target) {
        var rows = jdbc.queryForList(
                "SELECT level FROM forum.subscriptions WHERE user_id = ? AND target_type = ? AND target_id = ?",
                String.class,
                user,
                type,
                target);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void row(UUID user, String type, UUID target, String level) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.subscriptions (user_id, target_type, target_id, level, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                user,
                type,
                target,
                level,
                now,
                now);
    }

    private List<String> recipientsOfReply(int number) throws Exception {
        var payload = jdbc.queryForObject(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                        + " AND payload ->> 'threadId' = ? AND (payload ->> 'number')::int = ?",
                String.class,
                threadId().toString(),
                number);
        var ids = new ArrayList<String>();
        mapper.readTree(payload).get("recipientIds").forEach(id -> ids.add(id.asText()));
        return ids;
    }

    // --- GET /api/v1/forum/threads/{number}/subscription

    @Test
    void getThread_authorAutoWatching_othersInheritNormal() throws Exception {
        send(get(threadPath(thread)), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.level").value("WATCHING"))
                .andExpect(jsonPath("$.inherited").value(false));
        send(get(threadPath(thread)), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("NORMAL"))
                .andExpect(jsonPath("$.inherited").value(true));
    }

    @Test
    void getThread_categoryWatching_isInherited_unverifiedMayRead() throws Exception {
        row(bob, "CATEGORY", category, "WATCHING");

        send(get(threadPath(thread)), unverified(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("WATCHING"))
                .andExpect(jsonPath("$.inherited").value(true));
    }

    @Test
    void getThread_withoutTokenOrUnknownOrHidden_is401Or404() throws Exception {
        send(get(threadPath(thread)), null, null).andExpect(status().isUnauthorized());
        send(get(threadPath(999_999_999L)), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        send(get(threadPath(thread)), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    // --- PUT /api/v1/forum/threads/{number}/subscription

    @Test
    void setThread_success_writesOnlyTheCallersOwnRow() throws Exception {
        send(put(threadPath(thread)), member(bob), level("MUTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("MUTED"))
                .andExpect(jsonPath("$.inherited").value(false));
        send(put(threadPath(thread)), member(bob), level("WATCHING")).andExpect(status().isOk());

        assertThat(levelOf(bob, "THREAD", threadId())).isEqualTo("WATCHING");
        assertThat(levelOf(ada, "THREAD", threadId())).isEqualTo("WATCHING");
        send(put(threadPath(thread)), member(bob), level("NORMAL")).andExpect(status().isOk());
        assertThat(levelOf(ada, "THREAD", threadId())).isEqualTo("WATCHING");
    }

    @Test
    void setThread_mutedMember_mayStillWatch() throws Exception {
        mute(bob);

        send(put(threadPath(thread)), member(bob), level("WATCHING")).andExpect(status().isOk());

        assertThat(levelOf(bob, "THREAD", threadId())).isEqualTo("WATCHING");
    }

    @Test
    void setThread_missingOrUnknownLevel_isValidationFailed() throws Exception {
        send(put(threadPath(thread)), member(bob), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(threadPath(thread)), member(bob), level("LOUD")).andExpect(status().isBadRequest());
        assertThat(levelOf(bob, "THREAD", threadId())).isNull();
    }

    @Test
    void setThread_unverified_isForbidden() throws Exception {
        send(put(threadPath(thread)), unverified(bob), level("WATCHING")).andExpect(status().isForbidden());
        assertThat(levelOf(bob, "THREAD", threadId())).isNull();
    }

    @Test
    void setThread_unknownOrHidden_isNotFound() throws Exception {
        send(put(threadPath(999_999_999L)), member(bob), level("WATCHING")).andExpect(status().isNotFound());
        jdbc.update("UPDATE forum.threads SET status = 'PENDING_APPROVAL' WHERE number = ?", thread);
        send(put(threadPath(thread)), member(bob), level("WATCHING"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        assertThat(levelOf(bob, "THREAD", threadId())).isNull();
    }

    // --- DELETE /api/v1/forum/threads/{number}/subscription

    @Test
    void clearThread_backToTheCategoryLevel_twiceIsFine() throws Exception {
        row(bob, "CATEGORY", category, "WATCHING");
        send(put(threadPath(thread)), member(bob), level("NORMAL")).andExpect(status().isOk());

        send(delete(threadPath(thread)), member(bob), null).andExpect(status().isNoContent());
        send(delete(threadPath(thread)), member(bob), null).andExpect(status().isNoContent());

        send(get(threadPath(thread)), member(bob), null)
                .andExpect(jsonPath("$.level").value("WATCHING"))
                .andExpect(jsonPath("$.inherited").value(true));
        assertThat(levelOf(ada, "THREAD", threadId())).isEqualTo("WATCHING");
    }

    @Test
    void clearThread_unverifiedOrUnknown_is403Or404() throws Exception {
        send(delete(threadPath(thread)), unverified(ada), null).andExpect(status().isForbidden());
        send(delete(threadPath(999_999_999L)), member(ada), null).andExpect(status().isNotFound());
        assertThat(levelOf(ada, "THREAD", threadId())).isEqualTo("WATCHING");
    }

    // --- /api/v1/forum/categories/{slug}/subscription

    @Test
    void category_setGetClear() throws Exception {
        send(get(categoryPath(categorySlug)), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("NORMAL"))
                .andExpect(jsonPath("$.inherited").value(true));
        send(put(categoryPath(categorySlug)), member(bob), level("WATCHING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("WATCHING"))
                .andExpect(jsonPath("$.inherited").value(false));
        assertThat(levelOf(bob, "CATEGORY", category)).isEqualTo("WATCHING");

        send(delete(categoryPath(categorySlug)), member(bob), null).andExpect(status().isNoContent());

        assertThat(levelOf(bob, "CATEGORY", category)).isNull();
    }

    @Test
    void category_invalidForbiddenUnknown() throws Exception {
        send(put(categoryPath(categorySlug)), member(bob), level("")).andExpect(status().isBadRequest());
        send(put(categoryPath(categorySlug)), unverified(bob), level("WATCHING"))
                .andExpect(status().isForbidden());
        send(delete(categoryPath(categorySlug)), unverified(bob), null).andExpect(status().isForbidden());
        send(get(categoryPath("nope-" + tag)), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
        send(put(categoryPath("nope-" + tag)), member(bob), level("WATCHING")).andExpect(status().isNotFound());
        send(delete(categoryPath("nope-" + tag)), member(bob), null).andExpect(status().isNotFound());
        send(get(categoryPath(categorySlug)), null, null).andExpect(status().isUnauthorized());
        assertThat(levelOf(bob, "CATEGORY", category)).isNull();
    }

    // --- /api/v1/me/forum-settings

    @Test
    void settings_defaultOn_setOff_ownRowOnly() throws Exception {
        send(get(SETTINGS), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.autoWatch").value(true));

        send(put(SETTINGS), member(bob), mapper.createObjectNode().put("autoWatch", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoWatch").value(false));

        send(get(SETTINGS), member(bob), null).andExpect(jsonPath("$.autoWatch").value(false));
        send(get(SETTINGS), member(ada), null).andExpect(jsonPath("$.autoWatch").value(true));
    }

    @Test
    void settings_missingValueOrNoToken_is400Or401() throws Exception {
        send(put(SETTINGS), member(bob), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(SETTINGS), null, null).andExpect(status().isUnauthorized());
        send(put(SETTINGS), null, mapper.createObjectNode().put("autoWatch", false))
                .andExpect(status().isUnauthorized());
    }

    // --- Auto-watch and the recipients of forum.reply.created

    @Test
    void autoWatch_reply_watchesOnceKeepsAnExplicitLevelAndHonoursTheSetting() throws Exception {
        var carl = account("carl");
        var dana = account("dana");
        row(carl, "THREAD", threadId(), "MUTED");
        send(put(SETTINGS), member(dana), mapper.createObjectNode().put("autoWatch", false))
                .andExpect(status().isOk());

        reply(bob);
        reply(bob);
        reply(carl);
        reply(dana);

        assertThat(levelOf(bob, "THREAD", threadId())).isEqualTo("WATCHING");
        assertThat(levelOf(carl, "THREAD", threadId())).isEqualTo("MUTED");
        assertThat(levelOf(dana, "THREAD", threadId())).isNull();
    }

    @Test
    void replyCreated_recipients_areTheExactWatcherSet() throws Exception {
        var carl = account("carl");
        var muted = account("muted");
        var categoryWatcher = account("catw");
        var overridden = account("over");
        row(bob, "THREAD", threadId(), "WATCHING");
        row(carl, "THREAD", threadId(), "WATCHING");
        row(muted, "THREAD", threadId(), "MUTED");
        row(muted, "CATEGORY", category, "WATCHING");
        row(categoryWatcher, "CATEGORY", category, "WATCHING");
        row(overridden, "THREAD", threadId(), "NORMAL");
        row(overridden, "CATEGORY", category, "WATCHING");

        var number = reply(bob);

        assertThat(recipientsOfReply(number))
                .containsExactlyElementsOf(List.of(ada, carl, categoryWatcher).stream()
                        .sorted()
                        .map(UUID::toString)
                        .toList());
    }

    // --- Subscriptions.watch (the hand-over to CMS-08)

    @Test
    void watch_systemCall_writesWatchingOnlyWithoutARow() {
        var carl = account("carl");
        row(carl, "THREAD", threadId(), "MUTED");

        var bobWritten = transactions.execute(s -> subscriptions.watch(bob, threadId()));
        var again = transactions.execute(s -> subscriptions.watch(bob, threadId()));
        var carlWritten = transactions.execute(s -> subscriptions.watch(carl, threadId()));

        assertThat(bobWritten).isTrue();
        assertThat(again).isFalse();
        assertThat(carlWritten).isFalse();
        assertThat(levelOf(bob, "THREAD", threadId())).isEqualTo("WATCHING");
        assertThat(levelOf(carl, "THREAD", threadId())).isEqualTo("MUTED");
    }

    // --- the export and forum.account-deletion

    @Test
    void exporter_listsTargetsLevelsAndSettings() throws Exception {
        send(put(categoryPath(categorySlug)), member(ada), level("MUTED")).andExpect(status().isOk());
        send(put(SETTINGS), member(ada), mapper.createObjectNode().put("autoWatch", false))
                .andExpect(status().isOk());

        var data = (Map<?, ?>) exporter.export(ada).data();

        @SuppressWarnings("unchecked")
        var rows = (List<SubscriptionStore.ExportedSubscription>) data.get("subscriptions");
        assertThat(rows)
                .extracting(
                        SubscriptionStore.ExportedSubscription::targetType,
                        SubscriptionStore.ExportedSubscription::target,
                        SubscriptionStore.ExportedSubscription::level)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                TargetType.THREAD, String.valueOf(thread), WatchLevel.WATCHING),
                        org.assertj.core.groups.Tuple.tuple(TargetType.CATEGORY, categorySlug, WatchLevel.MUTED));
        assertThat(data.get("settings")).isEqualTo(new ForumSettings.ForumSettingsView(false));
    }

    @Test
    void accountDeletion_deletesSubscriptionsAndSettings_once() throws Exception {
        send(put(categoryPath(categorySlug)), member(ada), level("WATCHING")).andExpect(status().isOk());
        send(put(SETTINGS), member(ada), mapper.createObjectNode().put("autoWatch", false))
                .andExpect(status().isOk());
        send(put(threadPath(thread)), member(bob), level("WATCHING")).andExpect(status().isOk());
        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.subscriptions WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.member_settings WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(levelOf(bob, "THREAD", threadId())).isEqualTo("WATCHING");
    }
}
