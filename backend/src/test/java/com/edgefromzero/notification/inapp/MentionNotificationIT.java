package com.edgefromzero.notification.inapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.inapp.infrastructure.MentionSubscriber;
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
 * FRM-05 slice B2 against PostgreSQL (skipped without Docker), over the two modules through the event: a Reply posted
 * through the forum API names a Member, {@code forum.member.mentioned} is in the outbox, and {@code notification.mention}
 * writes one {@code MENTION} row with an e-mail delivery (the type's default channel) and the type's unsubscribe scope;
 * a second delivery writes nothing more, and a Member who turned the type off gets nothing.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class MentionNotificationIT extends PostgresTestBase {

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
    private long thread;
    private String slug;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        var tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada");
        bob = account("bob");
        carl = account("carl");
        var category = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                category,
                now,
                now,
                "n-" + tag,
                "Cat " + tag);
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

    /** Bob mentions Ada and Carl in a Reply; the outbox row of the Mention, as the relay would deliver it. */
    private EventEnvelope bobMentions() throws Exception {
        send(
                        post("/api/v1/forum/threads/" + thread + "/replies"),
                        bob,
                        mapper.createObjectNode()
                                .put("bodyHtml", "<p>@" + handleOf(ada) + " and @" + handleOf(carl) + "?</p>"))
                .andExpect(status().isCreated());
        var row = jdbc.queryForMap(
                "SELECT o.id, o.payload::text AS payload FROM forum.outbox_events o JOIN forum.threads t"
                        + " ON t.id = (o.payload ->> 'threadId')::uuid WHERE o.event_type = 'forum.member.mentioned'"
                        + " AND t.number = ?",
                thread);
        return new EventEnvelope(
                (UUID) row.get("id"), "forum.member.mentioned", 1, clock.instant(), "forum", mapper.readTree((String)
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
    void mention_defaultEmailChannel_rowAndScopedDelivery_offNothing_once() throws Exception {
        send(
                        put("/api/v1/me/notification-preferences/MENTION"),
                        carl,
                        mapper.createObjectNode().put("channel", "OFF"))
                .andExpect(status().isOk());
        var event = bobMentions();

        events.deliverTo(MentionSubscriber.NAME, event);
        events.deliverTo(MentionSubscriber.NAME, event);

        assertThat(notificationsOf(ada, event.eventId())).singleElement().satisfies(row -> {
            assertThat(row.get("type")).isEqualTo("MENTION");
            assertThat((String) row.get("title")).startsWith("Name bob mentioned you in Stops and targets");
            assertThat(row.get("link")).isEqualTo("/forum/t/" + thread + "/" + slug + "#reply-1");
        });
        assertThat(deliveriesOf(ada)).singleElement().satisfies(delivery -> {
            assertThat(delivery.get("template_code")).isEqualTo("NOTIFY_MENTION");
            assertThat(delivery.get("unsubscribe_type")).isEqualTo("MENTION");
        });
        assertThat(notificationsOf(carl, event.eventId())).isEmpty();
        assertThat(deliveriesOf(carl)).isEmpty();
        assertThat(notificationsOf(bob, event.eventId())).isEmpty();
    }
}
