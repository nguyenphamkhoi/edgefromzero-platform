package com.edgefromzero.forum.mention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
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

/**
 * FRM-05 against PostgreSQL (skipped without Docker): Mentions in a new Thread and in a Reply through the forum API,
 * the profile links in the stored body, {@code forum.mentions}, {@code forum.member.mentioned} in the outbox, the
 * mentioned watcher leaving {@code forum.reply.created}'s recipients, an edit adding and removing a Mention, a Muted
 * Thread, and the account-deletion subscriber.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class MentionsIT extends PostgresTestBase {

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
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID carl;
    private String adaHandle;
    private String bobHandle;
    private String carlHandle;
    private UUID category;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada");
        bob = account("bob");
        carl = account("carl");
        adaHandle = handleOf(ada);
        bobHandle = handleOf(bob);
        carlHandle = handleOf(carl);
        category = category("m-" + tag);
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

    private String handleOf(UUID id) {
        return jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, id);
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

    private ResultActions send(MockHttpServletRequestBuilder request, UUID member, JsonNode body) throws Exception {
        request.header("Authorization", "Bearer " + tokens.of(member, true, false, Role.MEMBER));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long startThread(UUID author, String bodyHtml) throws Exception {
        return read(send(
                                post("/api/v1/forum/threads"),
                                author,
                                mapper.createObjectNode()
                                        .put("categoryId", category.toString())
                                        .put("title", "Mentions in here " + tag)
                                        .put("bodyHtml", bodyHtml))
                        .andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private UUID threadId(long number) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);
    }

    private List<UUID> recorded(String type, UUID targetId) {
        return jdbc.queryForList(
                "SELECT mentioned_user_id FROM forum.mentions WHERE target_type = ? AND target_id = ?",
                UUID.class,
                type,
                targetId);
    }

    private List<JsonNode> outbox(String type, UUID threadId) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = ? AND payload ->> 'threadId' = ?"
                        + " ORDER BY created_at, id",
                String.class,
                type,
                threadId.toString());
        var payloads = new java.util.ArrayList<JsonNode>();
        for (var row : rows) {
            payloads.add(mapper.readTree(row));
        }
        return payloads;
    }

    private static List<String> ids(JsonNode array) {
        var ids = new java.util.ArrayList<String>();
        array.forEach(node -> ids.add(node.asText()));
        return ids;
    }

    // --- tests

    @Test
    void startThread_mentions_linkTheKnownRecordAndPublishOnceWithoutTheAuthor() throws Exception {
        var number = startThread(
                ada,
                "<p>@" + bobHandle.toUpperCase(java.util.Locale.ROOT) + " and @" + adaHandle + " and @ghost_" + tag
                        + ", mail " + carlHandle + "@example.com, <code>@" + carlHandle + "</code></p>");
        var threadId = threadId(number);

        var body = read(mvc.perform(get("/api/v1/public/forum/threads/" + number)))
                .get("bodyHtml")
                .asText();
        assertThat(body)
                .contains("<a data-mention=\"\" href=\"/members/" + bobHandle + "\" rel=\"noopener noreferrer"
                        + " nofollow ugc\">@" + bobHandle + "</a>")
                .contains("href=\"/members/" + adaHandle + "\"")
                .contains("@ghost_" + tag + ",")
                .contains("<code>@" + carlHandle + "</code>")
                .doesNotContain("/members/" + carlHandle);
        assertThat(recorded("THREAD", threadId)).containsExactly(bob);
        var events = outbox("forum.member.mentioned", threadId);
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.get("replyId").isNull()).isTrue();
            assertThat(event.get("replyNumber").isNull()).isTrue();
            assertThat(event.get("authorId").asText()).isEqualTo(ada.toString());
            assertThat(ids(event.get("mentionedUserIds"))).containsExactly(bob.toString());
        });
        assertThat(jdbc.queryForObject(
                        "SELECT event_version FROM forum.outbox_events WHERE event_type = 'forum.member.mentioned'"
                                + " AND payload ->> 'threadId' = ?",
                        Integer.class,
                        threadId.toString()))
                .isEqualTo(1);
    }

    @Test
    void postReply_mentionedWatcher_leavesTheRecipientsAndGetsTheMention() throws Exception {
        var number = startThread(ada, "<p>A question</p>");
        var threadId = threadId(number);
        send(
                        put("/api/v1/forum/threads/" + number + "/subscription"),
                        carl,
                        mapper.createObjectNode().put("level", "WATCHING"))
                .andExpect(status().isOk());

        var reply = read(send(
                        post("/api/v1/forum/threads/" + number + "/replies"),
                        bob,
                        mapper.createObjectNode().put("bodyHtml", "<p>@" + adaHandle + " see this</p>"))
                .andExpect(status().isCreated()));

        assertThat(reply.get("bodyHtml").asText()).contains("href=\"/members/" + adaHandle + "\"");
        var created = outbox("forum.reply.created", threadId);
        assertThat(ids(created.get(0).get("recipientIds"))).containsExactly(carl.toString());
        var mentioned = outbox("forum.member.mentioned", threadId);
        assertThat(mentioned).singleElement().satisfies(event -> {
            assertThat(event.get("replyNumber").asInt()).isEqualTo(1);
            assertThat(event.get("replyId").asText()).isNotBlank();
            assertThat(ids(event.get("mentionedUserIds"))).containsExactly(ada.toString());
        });
    }

    @Test
    void editReply_addingAndRemovingMentions_recordsAndPublishesOnlyTheNewMember() throws Exception {
        var number = startThread(ada, "<p>A question</p>");
        var threadId = threadId(number);
        var replies = "/api/v1/forum/threads/" + number + "/replies";
        send(post(replies), bob, mapper.createObjectNode().put("bodyHtml", "<p>@" + adaHandle + " hi</p>"))
                .andExpect(status().isCreated());
        var replyId = jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = 1", UUID.class, threadId);

        send(
                        put(replies + "/1"),
                        bob,
                        mapper.createObjectNode()
                                .put("bodyHtml", "<p>@" + carlHandle + " hi</p>")
                                .put("version", 0))
                .andExpect(status().isOk());

        assertThat(recorded("REPLY", replyId)).containsExactly(carl);
        var mentioned = outbox("forum.member.mentioned", threadId);
        assertThat(mentioned).hasSize(2);
        assertThat(ids(mentioned.get(1).get("mentionedUserIds"))).containsExactly(carl.toString());
        assertThat(outbox("forum.reply.created", threadId)).hasSize(1);
    }

    @Test
    void startThread_forgedAnchorAndMutedThread_noLinkForTheForgedNameAndNoEvent() throws Exception {
        send(
                        put("/api/v1/forum/categories/m-" + tag + "/subscription"),
                        bob,
                        mapper.createObjectNode().put("level", "MUTED"))
                .andExpect(status().isOk());

        var number = startThread(
                ada,
                "<p><a data-mention href=\"/members/" + carlHandle + "\">@" + bobHandle + "</a> and"
                        + " <a data-mention href=\"/members/" + carlHandle + "\">click</a></p>");
        var threadId = threadId(number);

        var body = read(mvc.perform(get("/api/v1/public/forum/threads/" + number)))
                .get("bodyHtml")
                .asText();
        assertThat(body).contains("/members/" + bobHandle).doesNotContain("/members/" + carlHandle);
        assertThat(recorded("THREAD", threadId)).containsExactly(bob);
        assertThat(outbox("forum.member.mentioned", threadId)).isEmpty();
    }

    @Test
    void accountDeletion_removesTheRowsNamingTheMember_twiceWithoutEffect() throws Exception {
        var number = startThread(ada, "<p>@" + bobHandle + " @" + carlHandle + "</p>");
        var threadId = threadId(number);
        var payload = mapper.createObjectNode().put("userId", bob.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, clock.instant(), "identity", payload);

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(recorded("THREAD", threadId)).containsExactly(carl);
    }
}
