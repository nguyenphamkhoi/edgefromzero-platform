package com.edgefromzero.notification.inapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.inapp.infrastructure.WatchedReplySubscriber;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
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

/**
 * FRM-10 slice B against PostgreSQL (skipped without Docker), over the two modules through the event: a Reply posted
 * through the forum API writes {@code forum.reply.created} with its watchers, and {@code notification.watched-reply}
 * turns the outbox row into {@code REPLY_IN_WATCHED} by each watcher's channel (NTF-04): {@code EMAIL} a row and a
 * delivery with the type's unsubscribe scope (which gives it {@code List-Unsubscribe}), {@code OFF} nothing, the default
 * {@code DIGEST} a row only. A second delivery writes nothing more; a hidden Thread writes nothing.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class WatchedReplyIT extends PostgresTestBase {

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
    private UUID dana;
    private UUID eve;
    private UUID category;
    private long thread;
    private String slug;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        var tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada");
        bob = account("bob");
        carl = account("carl");
        dana = account("dana");
        eve = account("eve");
        category = category("w-" + tag);
        var started = read(send(
                        post("/api/v1/forum/threads"),
                        ada,
                        mapper.createObjectNode()
                                .put("categoryId", category.toString())
                                .put("title", "Stops and targets " + tag)
                                .put("bodyHtml", "<p>A question</p>"))
                .andExpect(status().isCreated()));
        thread = started.get("number").asLong();
        slug = started.get("slug").asText();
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

    private UUID category(String categorySlug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                id,
                now,
                now,
                categorySlug,
                "Cat " + categorySlug);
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

    private void watchThread(UUID member) throws Exception {
        send(
                        put("/api/v1/forum/threads/" + thread + "/subscription"),
                        member,
                        mapper.createObjectNode().put("level", "WATCHING"))
                .andExpect(status().isOk());
    }

    private void channel(UUID member, String channel) throws Exception {
        send(
                        put("/api/v1/me/notification-preferences/REPLY_IN_WATCHED"),
                        member,
                        mapper.createObjectNode().put("channel", channel))
                .andExpect(status().isOk());
    }

    /** Eve replies; the outbox row of her Reply, as the relay would deliver it. */
    private EventEnvelope eveReplies() throws Exception {
        var number = read(send(
                                post("/api/v1/forum/threads/" + thread + "/replies"),
                                eve,
                                mapper.createObjectNode().put("bodyHtml", "<p>I use 2R.</p>"))
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
        var row = jdbc.queryForMap(
                "SELECT o.id, o.payload::text AS payload FROM forum.outbox_events o JOIN forum.threads t"
                        + " ON t.id = (o.payload ->> 'threadId')::uuid WHERE o.event_type = 'forum.reply.created'"
                        + " AND t.number = ? AND (o.payload ->> 'number')::int = ?",
                thread,
                number);
        return new EventEnvelope(
                (UUID) row.get("id"), "forum.reply.created", 1, clock.instant(), "forum", mapper.readTree((String)
                        row.get("payload")));
    }

    private List<Map<String, Object>> notificationsOf(UUID member, UUID event) {
        return jdbc.queryForList(
                "SELECT type, title, link FROM notification.notifications WHERE user_id = ? AND source_event_id = ?",
                member,
                event);
    }

    private List<Map<String, Object>> deliveriesOf(UUID member) {
        return jdbc.queryForList(
                "SELECT template_code, unsubscribe_type FROM notification.email_deliveries WHERE user_id = ?", member);
    }

    @Test
    void watchedReply_byChannel_emailRowAndScopedDelivery_offNothing_digestRowOnly_once() throws Exception {
        watchThread(bob);
        channel(bob, "EMAIL");
        watchThread(carl);
        channel(carl, "OFF");
        send(
                        put("/api/v1/forum/categories/"
                                + jdbc.queryForObject(
                                        "SELECT slug FROM forum.categories WHERE id = ?", String.class, category)
                                + "/subscription"),
                        dana,
                        mapper.createObjectNode().put("level", "WATCHING"))
                .andExpect(status().isOk());
        var event = eveReplies();
        assertThat(event.payload().get("recipientIds")).hasSize(4);

        events.deliverTo(WatchedReplySubscriber.NAME, event);
        events.deliverTo(WatchedReplySubscriber.NAME, event);

        var bobRows = notificationsOf(bob, event.eventId());
        assertThat(bobRows).singleElement().satisfies(row -> {
            assertThat(row.get("type")).isEqualTo("REPLY_IN_WATCHED");
            assertThat((String) row.get("title")).startsWith("Name eve replied in Stops and targets");
            assertThat(row.get("link")).isEqualTo("/forum/t/" + thread + "/" + slug + "#reply-1");
        });
        assertThat(deliveriesOf(bob)).singleElement().satisfies(delivery -> {
            assertThat(delivery.get("template_code")).isEqualTo("NOTIFY_REPLY_IN_WATCHED");
            assertThat(delivery.get("unsubscribe_type")).isEqualTo("REPLY_IN_WATCHED");
        });
        assertThat(notificationsOf(carl, event.eventId())).isEmpty();
        assertThat(deliveriesOf(carl)).isEmpty();
        assertThat(notificationsOf(dana, event.eventId())).hasSize(1);
        assertThat(deliveriesOf(dana)).isEmpty();
        assertThat(notificationsOf(ada, event.eventId())).hasSize(1);
        assertThat(notificationsOf(eve, event.eventId())).isEmpty();
    }

    @Test
    void watchedReply_threadHiddenMeanwhile_writesNothing() throws Exception {
        watchThread(bob);
        var event = eveReplies();
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);

        events.deliverTo(WatchedReplySubscriber.NAME, event);

        assertThat(notificationsOf(bob, event.eventId())).isEmpty();
        assertThat(notificationsOf(ada, event.eventId())).isEmpty();
    }
}
