package com.edgefromzero.notification.digest.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.digest.domain.DigestFrequency;
import com.edgefromzero.notification.email.application.EmailRenderer;
import com.edgefromzero.notification.facade.NotificationDataExporter;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.inapp.infrastructure.WatchedReplySubscriber;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NTF-05 against PostgreSQL (skipped without Docker): the digest settings endpoints, the daily and weekly runs (only
 * unread rows of types on {@code DIGEST}, new Posts unless {@code NEW_POST} is off, nothing without content, once per
 * Member and period), the hand-overs of NTF-04 and FRM-10, the erasure and the export. The identity and content facades
 * are faked, so a run reaches only the Members and Posts this class creates.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@AutoConfigureMockMvc
@Import(DigestIT.Fakes.class)
class DigestIT extends PostgresTestBase {

    private static final String SITE = "https://beta.example.test";
    private static final TypeReference<Map<String, Object>> VARIABLES = new TypeReference<>() {};

    /** The identity facade's contacts, faked: only the Members of this class are verified. */
    static class FakeContacts implements MemberContacts {
        final Map<UUID, String> addresses = new ConcurrentHashMap<>();

        @Override
        public Map<UUID, String> emailsOf(Set<UUID> ids) {
            var found = new HashMap<UUID, String>();
            ids.stream().filter(addresses::containsKey).forEach(id -> found.put(id, addresses.get(id)));
            return found;
        }

        @Override
        public List<Contact> verifiedMembers(UUID afterId, int limit) {
            return addresses.entrySet().stream()
                    .map(e -> new Contact(e.getKey(), e.getValue()))
                    .filter(c -> afterId == null || c.id().compareTo(afterId) > 0)
                    .sorted((a, b) -> a.id().compareTo(b.id()))
                    .limit(limit)
                    .toList();
        }
    }

    /** The content facade, faked: the Posts of the period are the ones a test sets. */
    static class FakePosts implements PostDirectory {
        final List<PublishedPost> period = new CopyOnWriteArrayList<>();
        final List<Instant[]> asked = new CopyOnWriteArrayList<>();

        @Override
        public Map<UUID, PublishedPost> findPublishedByIds(Collection<UUID> ids) {
            return Map.of();
        }

        @Override
        public Optional<PublishedPost> findPublishedBySlug(String slug) {
            return Optional.empty();
        }

        @Override
        public Optional<String> resolveRedirect(String path) {
            return Optional.empty();
        }

        @Override
        public PublishedInPeriod findPublishedBetween(Instant from, Instant to, int limit) {
            asked.add(new Instant[] {from, to});
            return new PublishedInPeriod(period.stream().limit(limit).toList(), period.size());
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        FakeContacts digestMemberContacts() {
            return new FakeContacts();
        }

        @Bean
        @Primary
        FakePosts digestPosts() {
            return new FakePosts();
        }
    }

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

    @Autowired
    private Digests digests;

    @Autowired
    private Notifications notifications;

    @Autowired
    private EmailRenderer renderer;

    @Autowired
    private DigestErasure erasure;

    @Autowired
    private NotificationDataExporter exporter;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private FakeContacts contacts;

    @Autowired
    private FakePosts posts;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestTokens tokens;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        posts.period.clear();
    }

    // --- fixtures

    /** A live, verified Member the fake contacts know; returns its id. */
    private UUID member(String name) {
        var id = account(name);
        contacts.addresses.put(id, name + "-" + tag + "@example.com");
        return id;
    }

    private UUID account(String name) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = name + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + name,
                now);
        jdbc.update(
                "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                id,
                Role.MEMBER.name(),
                now);
        return id;
    }

    private void notify(UUID member, NotificationType type, String title) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> notifications.notify(
                        Set.of(member), type, title, "/forum/t/1/" + tag + "#reply-1", UUID.randomUUID()));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, UUID member, JsonNode body) throws Exception {
        request.header("Authorization", "Bearer " + tokens.of(member, true, false, Role.MEMBER));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private void frequency(UUID member, String frequency) throws Exception {
        send(
                        put("/api/v1/me/digest-settings"),
                        member,
                        mapper.createObjectNode().put("frequency", frequency))
                .andExpect(status().isOk());
    }

    private void channel(UUID member, String type, String channel) throws Exception {
        send(
                        put("/api/v1/me/notification-preferences/" + type),
                        member,
                        mapper.createObjectNode().put("channel", channel))
                .andExpect(status().isOk());
    }

    private List<Map<String, Object>> digestsOf(UUID member) {
        return jdbc.queryForList(
                "SELECT to_address, priority, unsubscribe_type, variables::text AS variables"
                        + " FROM notification.email_deliveries WHERE user_id = ? AND template_code = 'NOTIFY_DIGEST'",
                member);
    }

    private Map<String, Object> variablesOf(Map<String, Object> delivery) throws Exception {
        return mapper.readValue((String) delivery.get("variables"), VARIABLES);
    }

    @SuppressWarnings("unchecked")
    private List<String> titlesOf(Map<String, Object> delivery) throws Exception {
        var titles = new ArrayList<String>();
        for (var item : (List<Map<String, String>>) variablesOf(delivery).get("items")) {
            titles.add(item.get("title"));
        }
        return titles;
    }

    private long runsOf(UUID member) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.digest_runs WHERE user_id = ?", Long.class, member);
    }

    private PostDirectory.PublishedPost publishedPost(String title) {
        return new PostDirectory.PublishedPost(
                UUID.randomUUID(),
                "slug-" + tag + "-" + title.length(),
                title,
                "Excerpt",
                "article",
                null,
                null,
                null,
                null,
                clock.instant().minus(1, ChronoUnit.HOURS),
                null);
    }

    // --- the settings endpoints

    @Test
    void digestSettings_noRow_isWeekly_setDaily_isOwnRowOnly() throws Exception {
        var ada = member("ada");
        var bob = member("bob");

        send(get("/api/v1/me/digest-settings"), ada, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.frequency").value("WEEKLY"));
        send(put("/api/v1/me/digest-settings"), ada, mapper.createObjectNode().put("frequency", "DAILY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.frequency").value("DAILY"));
        frequency(ada, "DAILY");

        send(get("/api/v1/me/digest-settings"), ada, null)
                .andExpect(jsonPath("$.frequency").value("DAILY"));
        send(get("/api/v1/me/digest-settings"), bob, null)
                .andExpect(jsonPath("$.frequency").value("WEEKLY"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.digest_settings WHERE user_id = ?", Long.class, ada))
                .isEqualTo(1);
    }

    @Test
    void setDigestFrequency_missingOrUnknownValue_is400() throws Exception {
        var ada = member("ada");

        send(put("/api/v1/me/digest-settings"), ada, mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put("/api/v1/me/digest-settings"), ada, mapper.createObjectNode().put("frequency", "HOURLY"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void digestSettings_withoutToken_is401() throws Exception {
        mvc.perform(get("/api/v1/me/digest-settings")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/me/digest-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"frequency\":\"DAILY\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- the runs

    @Test
    void dailyRun_digestRows_oneDigestWithThemAndTheRerunSendsNothing() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        notify(ada, NotificationType.REPLY_IN_WATCHED, "Bob replied in <b>Stops</b> " + tag);

        digests.run(DigestFrequency.DAILY);
        digests.run(DigestFrequency.DAILY);

        assertThat(digestsOf(ada)).singleElement().satisfies(delivery -> {
            assertThat(delivery.get("to_address")).isEqualTo("ada-" + tag + "@example.com");
            assertThat(delivery.get("priority")).isEqualTo("DIGEST");
            assertThat(delivery.get("unsubscribe_type")).isEqualTo("DIGEST");
            var variables = variablesOf(delivery);
            assertThat(variables).containsEntry("displayName", "Name ada").containsEntry("periodLabel", "daily");
            assertThat(variables.get("items"))
                    .isEqualTo(List.of(Map.of(
                            "title", "Bob replied in <b>Stops</b> " + tag,
                            "link", SITE + "/forum/t/1/" + tag + "#reply-1")));
        });
        assertThat(runsOf(ada)).isEqualTo(1);
    }

    @Test
    void dailyRun_typesOffTheDigestReadRowsAndNoPosts_noEmailAndNoRun() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        channel(ada, "NEW_POST", "OFF");
        notify(ada, NotificationType.ANSWER_ACCEPTED, "In-app only " + tag);
        channel(ada, "MENTION", "IN_APP");
        notify(ada, NotificationType.MENTION, "Mention in-app " + tag);
        notify(ada, NotificationType.REPLY_IN_WATCHED, "Already read " + tag);
        jdbc.update("UPDATE notification.notifications SET read_at = created_at WHERE user_id = ?", ada);
        posts.period.add(publishedPost("Hidden by NEW_POST off"));

        digests.run(DigestFrequency.DAILY);

        assertThat(digestsOf(ada)).isEmpty();
        assertThat(runsOf(ada)).isZero();
    }

    @Test
    void dailyRun_mixedChannels_onlyTheDigestTypesAndThePosts() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        channel(ada, "ANSWER_ACCEPTED", "DIGEST");
        notify(ada, NotificationType.ANSWER_ACCEPTED, "Accepted " + tag);
        notify(ada, NotificationType.REPORT_OUTCOME, "Report in-app " + tag);
        posts.period.add(publishedPost("Risk"));

        digests.run(DigestFrequency.DAILY);

        assertThat(digestsOf(ada))
                .singleElement()
                .satisfies(delivery ->
                        assertThat(titlesOf(delivery)).containsExactly("Accepted " + tag, "New post: Risk"));
        var asked = posts.asked.get(posts.asked.size() - 1);
        assertThat(asked[1].toEpochMilli() - asked[0].toEpochMilli()).isEqualTo(24L * 3600 * 1000);
    }

    @Test
    void dailyRun_memberWithoutAddress_isSkipped() throws Exception {
        var unverified = account("unverified");
        frequency(unverified, "DAILY");
        notify(unverified, NotificationType.REPLY_IN_WATCHED, "No address " + tag);

        digests.run(DigestFrequency.DAILY);

        assertThat(digestsOf(unverified)).isEmpty();
        assertThat(runsOf(unverified)).isZero();
    }

    @Test
    void weeklyRun_newPosts_everyWeeklyMemberButNotTheDailyOnes_sevenDays_andNMore() throws Exception {
        var ada = member("ada");
        var bob = member("bob");
        frequency(bob, "DAILY");
        for (var i = 0; i < 12; i++) {
            posts.period.add(publishedPost("Post " + i));
        }

        digests.run(DigestFrequency.WEEKLY);
        digests.run(DigestFrequency.WEEKLY);

        assertThat(digestsOf(ada)).singleElement().satisfies(delivery -> {
            assertThat(variablesOf(delivery)).containsEntry("periodLabel", "weekly");
            var titles = titlesOf(delivery);
            assertThat(titles).hasSize(11).startsWith("New post: Post 0").endsWith("And 2 more new posts");
        });
        assertThat(digestsOf(bob)).isEmpty();
        var asked = posts.asked.get(posts.asked.size() - 1);
        assertThat(asked[1].toEpochMilli() - asked[0].toEpochMilli()).isEqualTo(7L * 24 * 3600 * 1000);
    }

    @Test
    void digest_renders_titlesAsTextAndTheUnsubscribeLink() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        notify(ada, NotificationType.REPLY_IN_WATCHED, "<script>x</script> thread " + tag);
        digests.run(DigestFrequency.DAILY);
        var variables = new HashMap<>(variablesOf(digestsOf(ada).get(0)));
        variables.put("unsubscribeUrl", SITE + "/unsubscribe#token=t");

        var rendered = renderer.render("NOTIFY_DIGEST", variables);

        assertThat(rendered.subject()).isEqualTo("Your daily digest from EdgeFromZero");
        assertThat(rendered.html())
                .doesNotContain("<script>")
                .contains("&lt;script&gt;x&lt;/script&gt; thread " + tag)
                .contains("href=\"" + SITE + "/forum/t/1/" + tag + "#reply-1\"")
                .contains(SITE + "/unsubscribe#token=t");
    }

    // --- hand-overs

    @Test
    void handOverFromNtf04_replyInWatchedSetToDigest_landsInOneDigest() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        channel(ada, "REPLY_IN_WATCHED", "DIGEST");
        notify(ada, NotificationType.REPLY_IN_WATCHED, "Hand-over " + tag);

        digests.run(DigestFrequency.DAILY);

        assertThat(digestsOf(ada))
                .singleElement()
                .satisfies(delivery -> assertThat(titlesOf(delivery)).containsExactly("Hand-over " + tag));
    }

    @Test
    void handOverFromFrm10_replyCreatedForWatchers_oneDigestEachWithTheThread_secondRunNothing() throws Exception {
        var ada = member("ada");
        var bob = member("bob");
        var eve = member("eve");
        frequency(ada, "DAILY");
        frequency(bob, "DAILY");
        var category = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                category,
                now,
                now,
                "d-" + tag,
                "Cat " + tag);
        var started = mapper.readTree(send(
                        post("/api/v1/forum/threads"),
                        ada,
                        mapper.createObjectNode()
                                .put("categoryId", category.toString())
                                .put("title", "Digest thread " + tag)
                                .put("bodyHtml", "<p>A question</p>"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
        var thread = started.get("number").asLong();
        var slug = started.get("slug").asText();
        send(
                        put("/api/v1/forum/threads/" + thread + "/subscription"),
                        bob,
                        mapper.createObjectNode().put("level", "WATCHING"))
                .andExpect(status().isOk());
        var number = mapper.readTree(send(
                                post("/api/v1/forum/threads/" + thread + "/replies"),
                                eve,
                                mapper.createObjectNode().put("bodyHtml", "<p>I use 2R.</p>"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("number")
                .asInt();
        var row = jdbc.queryForMap(
                "SELECT o.id, o.payload::text AS payload FROM forum.outbox_events o JOIN forum.threads t"
                        + " ON t.id = (o.payload ->> 'threadId')::uuid WHERE o.event_type = 'forum.reply.created'"
                        + " AND t.number = ? AND (o.payload ->> 'number')::int = ?",
                thread,
                number);
        var event = new EventEnvelope(
                (UUID) row.get("id"), "forum.reply.created", 1, clock.instant(), "forum", mapper.readTree((String)
                        row.get("payload")));
        events.deliverTo(WatchedReplySubscriber.NAME, event);

        digests.run(DigestFrequency.DAILY);
        digests.run(DigestFrequency.DAILY);

        for (var watcher : List.of(ada, bob)) {
            assertThat(digestsOf(watcher)).singleElement().satisfies(delivery -> {
                @SuppressWarnings("unchecked")
                var items = (List<Map<String, String>>) variablesOf(delivery).get("items");
                assertThat(items).singleElement().satisfies(item -> {
                    assertThat(item.get("title")).contains("Digest thread " + tag);
                    assertThat(item.get("link")).isEqualTo(SITE + "/forum/t/" + thread + "/" + slug + "#reply-1");
                });
            });
        }
        assertThat(digestsOf(eve)).isEmpty();
    }

    // --- erasure and export

    @Test
    void erasureAndExport_deleteTheSettingAndRuns_exportTheFrequency() throws Exception {
        var ada = member("ada");
        frequency(ada, "DAILY");
        notify(ada, NotificationType.REPLY_IN_WATCHED, "Erased " + tag);
        digests.run(DigestFrequency.DAILY);
        assertThat(runsOf(ada)).isEqualTo(1);

        @SuppressWarnings("unchecked")
        var section = (Map<String, Object>) exporter.export(ada).data();
        assertThat(section).containsEntry("digestFrequency", DigestFrequency.DAILY);

        assertThat(erasure.eraseOf(ada)).isEqualTo(2);
        assertThat(erasure.eraseOf(ada)).isZero();
        assertThat(runsOf(ada)).isZero();
        send(get("/api/v1/me/digest-settings"), ada, null)
                .andExpect(jsonPath("$.frequency").value("WEEKLY"));
    }
}
