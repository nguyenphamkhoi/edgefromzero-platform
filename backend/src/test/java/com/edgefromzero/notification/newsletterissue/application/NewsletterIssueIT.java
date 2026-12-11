package com.edgefromzero.notification.newsletterissue.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.content.facade.PostDirectory.PublishedPost;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.EmailSenderRound;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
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

/**
 * NTF-07 against PostgreSQL (skipped without Docker): the eight endpoints with their cases, the sender job's rounds
 * (each confirmed subscriber once, the daily cap, two rounds at once, the finish), and the hand-overs of NTF-06 and NTF-04
 * (the one-click unsubscribe from an issue's header). Other test classes leave subscribers and deliveries in the shared
 * database, so a test asserts only on its own subscribers, issues and deliveries; a leftover {@code SENDING} issue is
 * closed before each test, because only one issue may send at a time.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {
            "management.server.port=",
            "platform.public-url=https://beta.example.test",
            "platform.mail.daily-limit=1000000"
        })
@AutoConfigureMockMvc
@Import(NewsletterIssueIT.Fakes.class)
class NewsletterIssueIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/newsletter/issues";
    private static final String SITE = "https://beta.example.test";
    private static final Pattern HEADER_URL =
            Pattern.compile("^<(https://beta\\.example\\.test/api/v1/public/unsubscribe/[A-Za-z0-9_-]{43})>$");

    static class RecordingSender implements EmailSender {
        final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(OutgoingEmail email) {
            sent.add(email);
        }
    }

    /** The identity facade, faked: the verified addresses this test gives. */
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
            return List.of();
        }
    }

    /** The content facade, faked: only the Posts this test publishes are known. */
    static class FakePosts implements PostDirectory {
        final Map<UUID, PublishedPost> published = new ConcurrentHashMap<>();

        @Override
        public Map<UUID, PublishedPost> findPublishedByIds(Collection<UUID> ids) {
            var found = new HashMap<UUID, PublishedPost>();
            ids.stream().filter(published::containsKey).forEach(id -> found.put(id, published.get(id)));
            return found;
        }

        @Override
        public Optional<PublishedPost> findPublishedBySlug(String slug) {
            return published.values().stream()
                    .filter(p -> p.slug().equals(slug))
                    .findFirst();
        }

        @Override
        public Optional<String> resolveRedirect(String path) {
            return Optional.empty();
        }

        @Override
        public PublishedInPeriod findPublishedBetween(Instant from, Instant to, int limit) {
            return new PublishedInPeriod(List.of(), 0);
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        RecordingSender issueEmailSender() {
            return new RecordingSender();
        }

        @Bean
        @Primary
        FakeContacts issueMemberContacts() {
            return new FakeContacts();
        }

        @Bean
        @Primary
        FakePosts issuePosts() {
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
    private ObjectMapper json;

    @Autowired
    private RecordingSender sender;

    @Autowired
    private FakeContacts contacts;

    @Autowired
    private FakePosts posts;

    @Autowired
    private NewsletterSender newsletterSender;

    @Autowired
    private EmailSenderRound round;

    @Autowired
    private NewsletterIssueStore store;

    @Autowired
    private EmailDeliveryService deliveries;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID admin;
    private String prefix;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        admin = UUID.randomUUID();
        prefix = "ntf07-" + UUID.randomUUID().toString().substring(0, 8);
        sender.sent.clear();
        jdbc.update("UPDATE notification.newsletter_issues SET status = 'SENT', finished_at = now()"
                + " WHERE status = 'SENDING'");
    }

    // helpers

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", token));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return call(request, adminToken());
    }

    private ResultActions create(String subject, String bodyHtml) throws Exception {
        return call(post(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("subject", subject, "bodyHtml", bodyHtml))));
    }

    private UUID draft() throws Exception {
        var body = create(
                        prefix + " issue",
                        "<p>Hello <a href=\"https://example.test/x\">readers</a></p>"
                                + "<p><img src=\"/media/content/p/1.png\" alt=\"Chart\"></p>")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(json.readTree(body).get("id").asText());
    }

    private UUID subscriber(String status, Instant confirmedAt) {
        var id = Ids.newId();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO notification.newsletter_subscribers (id, email, status, source, confirmed_at,"
                        + " unsubscribed_at, created_at, updated_at, created_by, updated_by)"
                        + " VALUES (?, ?, ?, 'form', ?, ?, ?, ?, 'test', 'test')",
                id,
                prefix + "-" + id.toString().substring(24) + "@example.test",
                status,
                confirmedAt == null ? null : Timestamp.from(confirmedAt),
                "UNSUBSCRIBED".equals(status) ? now : null,
                now,
                now);
        return id;
    }

    private UUID confirmed() {
        return subscriber("CONFIRMED", clock.instant().minusSeconds(60));
    }

    private void start(UUID issue) throws Exception {
        call(post(BASE + "/" + issue + "/send")).andExpect(status().isAccepted());
    }

    private int sendsOf(UUID issue, UUID subscriberId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.newsletter_sends WHERE issue_id = ? AND subscriber_id = ?",
                Integer.class,
                issue,
                subscriberId);
    }

    private int deliveriesTo(UUID subscriberId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.email_deliveries WHERE unsubscribe_subscriber_id = ?"
                        + " AND template_code = 'NEWSLETTER_ISSUE'",
                Integer.class,
                subscriberId);
    }

    private String addressOf(UUID subscriberId) {
        return jdbc.queryForObject(
                "SELECT email FROM notification.newsletter_subscribers WHERE id = ?", String.class, subscriberId);
    }

    private String statusOf(UUID issue) {
        return jdbc.queryForObject(
                "SELECT status FROM notification.newsletter_issues WHERE id = ?", String.class, issue);
    }

    // create, from post, list, get, update

    @Test
    void createNewsletterIssue_valid_201DraftWithSanitizedBody() throws Exception {
        create("  " + prefix + " weekly  ", "<p>Hi<script>alert(1)</script></p><p onclick=\"x()\">there</p>")
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.subject").value(prefix + " weekly"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.bodyHtml").value("<p>Hi</p><p>there</p>"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.queuedCount").value(0));
    }

    @Test
    void createNewsletterIssue_shortSubjectEmptyBodyOrMissingField_400ValidationFailed() throws Exception {
        create("ab", "<p>x</p>")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        create(prefix, "<p> </p>")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void newsletterEndpoints_memberOrAdminWithoutMfa_403() throws Exception {
        var member = "Bearer " + tokens.of(admin, true, true, Role.MEMBER);
        var noMfa = "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN);
        call(get(BASE), member).andExpect(status().isForbidden());
        call(get(BASE), noMfa).andExpect(status().isForbidden());
        call(
                        post(BASE)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"subject\":\"abc\",\"bodyHtml\":\"<p>x</p>\"}"),
                        member)
                .andExpect(status().isForbidden());
        var issue = draft();
        call(post(BASE + "/" + issue + "/send"), member).andExpect(status().isForbidden());
        assertThat(statusOf(issue)).isEqualTo("DRAFT");
    }

    @Test
    void createNewsletterIssueFromPost_published_201TitleExcerptAndLinkToThePost() throws Exception {
        var postId = UUID.randomUUID();
        posts.published.put(
                postId,
                new PublishedPost(
                        postId,
                        prefix + "-slug",
                        "Risk < reward " + prefix,
                        "Size & risk",
                        "article",
                        null,
                        null,
                        null,
                        null,
                        clock.instant(),
                        null));

        call(post(BASE + "/from-post/" + postId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subject").value("Risk < reward " + prefix))
                .andExpect(jsonPath("$.postId").value(postId.toString()))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.bodyHtml")
                        .value("<p>Size &amp; risk</p><p><a href=\"" + SITE + "/posts/" + prefix
                                + "-slug\">Read the post</a></p>"));
    }

    @Test
    void createNewsletterIssueFromPost_notPublishedOrUnknown_409PostNotPublished() throws Exception {
        call(post(BASE + "/from-post/" + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHED"));
    }

    @Test
    void listNewsletterIssues_newestFirstWithStatusFilter_badSize400() throws Exception {
        var older = draft();
        var newer = draft();

        var page = json.readTree(call(get(BASE).param("size", "100"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        var ids = new java.util.ArrayList<String>();
        page.get("items").forEach(item -> ids.add(item.get("id").asText()));
        assertThat(ids).containsSubsequence(newer.toString(), older.toString());
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(page.get("items").get(0).has("bodyHtml")).isFalse();

        call(get(BASE).param("status", "SENT").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + newer + "')]").isEmpty());
        call(get(BASE).param("size", "101")).andExpect(status().isBadRequest());
        call(get(BASE).param("page", "-1")).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void getNewsletterIssue_unknown_404() throws Exception {
        call(get(BASE + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
        call(get(BASE + "/" + UUID.randomUUID() + "/preview")).andExpect(status().isNotFound());
        call(post(BASE + "/" + UUID.randomUUID() + "/test")).andExpect(status().isNotFound());
        call(post(BASE + "/" + UUID.randomUUID() + "/send")).andExpect(status().isNotFound());
    }

    private ResultActions update(UUID id, String subject, String bodyHtml, long version) throws Exception {
        return call(put(BASE + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                        json.writeValueAsString(Map.of("subject", subject, "bodyHtml", bodyHtml, "version", version))));
    }

    @Test
    void updateNewsletterIssue_draft_200NewVersion_staleVersion409Conflict_invalid400_unknown404() throws Exception {
        var id = draft();

        update(id, prefix + " edited", "<p>New <b>text</b></p>", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value(prefix + " edited"))
                .andExpect(jsonPath("$.version").value(1));
        update(id, prefix + " again", "<p>x</p>", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        update(id, "x", "<p>x</p>", 1).andExpect(status().isBadRequest());
        update(UUID.randomUUID(), prefix, "<p>x</p>", 0).andExpect(status().isNotFound());
        call(get(BASE + "/" + id)).andExpect(jsonPath("$.subject").value(prefix + " edited"));
    }

    @Test
    void updateNewsletterIssue_notADraft_409IssueNotEditable() throws Exception {
        confirmed();
        var id = draft();
        start(id);

        update(id, prefix + " late edit", "<p>x</p>", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ISSUE_NOT_EDITABLE"));
    }

    // preview and test send

    @Test
    void previewNewsletterIssue_asASubscriberGetsIt_absoluteLinksAndUnsubscribeLink() throws Exception {
        var id = draft();

        call(get(BASE + "/" + id + "/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value(prefix + " issue"))
                .andExpect(jsonPath("$.html")
                        .value(org.hamcrest.Matchers.containsString("src=\"" + SITE + "/media/content/p/1.png\"")))
                .andExpect(jsonPath("$.html").value(org.hamcrest.Matchers.containsString(SITE + "/unsubscribe")))
                .andExpect(jsonPath("$.text")
                        .value(org.hamcrest.Matchers.containsString("Hello readers (https://example.test/x)")));
    }

    @Test
    void sendNewsletterTest_ownAddress_202OneDeliveryWithoutScope_sixthInAnHour429() throws Exception {
        contacts.addresses.put(admin, prefix + "-admin@example.test");
        var id = draft();

        for (int i = 0; i < NewsletterIssues.TEST_SENDS_PER_HOUR; i++) {
            call(post(BASE + "/" + id + "/test")).andExpect(status().isAccepted());
        }
        call(post(BASE + "/" + id + "/test"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        var rows = jdbc.queryForList(
                "SELECT to_address, priority, unsubscribe_type, variables->>'subject' AS subject,"
                        + " variables->>'bodyHtml' AS body FROM notification.email_deliveries WHERE user_id = ?",
                admin);
        assertThat(rows).hasSize(NewsletterIssues.TEST_SENDS_PER_HOUR);
        assertThat(rows.get(0))
                .containsEntry("to_address", prefix + "-admin@example.test")
                .containsEntry("priority", "NEWSLETTER")
                .containsEntry("subject", "[Test] " + prefix + " issue");
        assertThat(rows.get(0).get("unsubscribe_type")).isNull();
        assertThat((String) rows.get(0).get("body")).contains("Test send");
    }

    @Test
    void sendNewsletterTest_noVerifiedAddress_409EmailNotAvailable() throws Exception {
        var id = draft();

        call(post(BASE + "/" + id + "/test"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_AVAILABLE"));
    }

    // start the send

    @Test
    void startNewsletterSend_draft_202SendingWithRecipientCountAndAudit_againOrAnother409() throws Exception {
        confirmed();
        var id = draft();
        var other = draft();
        var confirmedNow = store.countConfirmed();

        call(post(BASE + "/" + id + "/send"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("SENDING"))
                .andExpect(jsonPath("$.recipientCount").value(confirmedNow))
                .andExpect(jsonPath("$.startedAt").isNotEmpty());
        call(post(BASE + "/" + id + "/send"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ISSUE_NOT_SENDABLE"));
        call(post(BASE + "/" + other + "/send"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ISSUE_SEND_IN_PROGRESS"));

        var audit = jdbc.queryForList(
                "SELECT payload::text FROM notification.outbox_events WHERE payload->>'targetId' = ?"
                        + " AND payload->>'action' = 'newsletter.sent' AND payload->>'actorId' = ?",
                String.class,
                id.toString(),
                admin.toString());
        assertThat(audit).hasSize(1);
        var entry = json.readTree(audit.get(0));
        assertThat(entry.get("targetType").asText()).isEqualTo("newsletter-issue");
        assertThat(entry.get("after").get("recipientCount").asInt()).isEqualTo(confirmedNow);
        assertThat(statusOf(other)).isEqualTo("DRAFT");
    }

    // the sender job

    @Test
    void queueRound_queuesEachConfirmedSubscriberOnce_skipsPendingUnsubscribedAndLateConfirmed() throws Exception {
        var a = confirmed();
        var b = confirmed();
        var pending = subscriber("PENDING", null);
        var left = subscriber("UNSUBSCRIBED", clock.instant().minusSeconds(120));
        var id = draft();
        start(id);
        var startedAt = jdbc.queryForObject(
                "SELECT started_at FROM notification.newsletter_issues WHERE id = ?", Timestamp.class, id);
        var late = subscriber("CONFIRMED", startedAt.toInstant().plusSeconds(1));

        drain();
        drain();

        assertThat(List.of(sendsOf(id, a), sendsOf(id, b))).containsOnly(1);
        assertThat(List.of(sendsOf(id, pending), sendsOf(id, left), sendsOf(id, late)))
                .containsOnly(0);
        assertThat(deliveriesTo(a)).isEqualTo(1);
        var delivery = jdbc.queryForMap(
                "SELECT to_address, priority, unsubscribe_type, user_id, variables->>'bodyHtml' AS body"
                        + " FROM notification.email_deliveries WHERE unsubscribe_subscriber_id = ?",
                a);
        assertThat(delivery)
                .containsEntry("to_address", addressOf(a))
                .containsEntry("priority", "NEWSLETTER")
                .containsEntry("unsubscribe_type", "NEWSLETTER");
        assertThat(delivery.get("user_id")).isNull();
        assertThat((String) delivery.get("body"))
                .contains(SITE + "/media/content/p/1.png")
                .doesNotContain("Test send");
    }

    @Test
    void queueRound_dailyCap_queuesAtMostTheDaysRemainingSlots() throws Exception {
        confirmed();
        confirmed();
        confirmed();
        var id = draft();
        start(id);
        var used = store.sentToday(clock.instant()) + store.pendingNewsletterDeliveries();
        var capped = new NewsletterSender(store, deliveries, transactionManager, clock, used + 2, SITE);

        assertThat(capped.queueRound()).isEqualTo(2);
        assertThat(capped.queueRound()).isZero();
        assertThat(store.pendingNewsletterDeliveries()).isEqualTo(used + 2 - store.sentToday(clock.instant()));
    }

    @Test
    void queueRound_twoRoundsAtOnce_queueEachSubscriberOnce() throws Exception {
        var mine = List.of(confirmed(), confirmed(), confirmed(), confirmed(), confirmed());
        var id = draft();
        start(id);
        var pool = Executors.newFixedThreadPool(2);
        var go = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> {
                go.await();
                return newsletterSender.queueRound();
            });
            var second = pool.submit(() -> {
                go.await();
                return newsletterSender.queueRound();
            });
            go.countDown();
            first.get(60, TimeUnit.SECONDS);
            second.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        for (var subscriberId : mine) {
            assertThat(sendsOf(id, subscriberId)).isEqualTo(1);
            assertThat(deliveriesTo(subscriberId)).isEqualTo(1);
        }
    }

    @Test
    void queueRound_everyDeliveryEnded_issueBecomesSentWithCounts() throws Exception {
        var a = confirmed();
        var id = draft();
        start(id);

        for (int i = 0; i < 30 && !"SENT".equals(statusOf(id)); i++) {
            newsletterSender.queueRound();
            round.runRound();
        }

        assertThat(statusOf(id)).isEqualTo("SENT");
        var issue = json.readTree(call(get(BASE + "/" + id))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        assertThat(issue.get("finishedAt").isNull()).isFalse();
        assertThat(issue.get("sentCount").asInt())
                .isEqualTo(issue.get("queuedCount").asInt());
        assertThat(issue.get("queuedCount").asInt()).isPositive();
        assertThat(sender.sent).anySatisfy(email -> assertThat(email.to()).isEqualTo(addressOf(a)));
    }

    /** Queues and sends until nothing is left for this round. */
    private void drain() {
        while (newsletterSender.queueRound() > 0) {
            // keep queuing
        }
    }

    // hand-over from NTF-04 and NTF-06: the one-click unsubscribe of an issue

    @Test
    void unsubscribe_headerUrlOfAnIssueDelivery_unsubscribesTheSubscriber_andTheNextIssueSkipsIt() throws Exception {
        var leaving = confirmed();
        var id = draft();
        start(id);
        drain();
        for (int i = 0; i < 30 && sender.sent.stream().noneMatch(e -> e.to().equals(addressOf(leaving))); i++) {
            round.runRound();
        }
        var email = sender.sent.stream()
                .filter(e -> e.to().equals(addressOf(leaving)))
                .findFirst()
                .orElseThrow();
        assertThat(email.headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        var matcher = HEADER_URL.matcher(email.headers().get("List-Unsubscribe"));
        assertThat(matcher.matches()).isTrue();
        assertThat(email.html()).contains(SITE + "/unsubscribe#token=");

        mvc.perform(post(matcher.group(1).substring(SITE.length()))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                        "SELECT status FROM notification.newsletter_subscribers WHERE id = ?", String.class, leaving))
                .isEqualTo("UNSUBSCRIBED");
        jdbc.update("UPDATE notification.newsletter_issues SET status = 'SENT' WHERE id = ?", id);
        var staying = confirmed();
        var next = draft();
        start(next);
        drain();
        assertThat(sendsOf(next, leaving)).isZero();
        assertThat(sendsOf(next, staying)).isEqualTo(1);
    }
}
