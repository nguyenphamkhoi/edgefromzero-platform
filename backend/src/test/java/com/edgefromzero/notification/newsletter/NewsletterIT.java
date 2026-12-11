package com.edgefromzero.notification.newsletter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.notification.facade.NotificationDataExporter;
import com.edgefromzero.notification.newsletter.application.ConfirmSubscription;
import com.edgefromzero.notification.newsletter.application.NewsletterSubscribers;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * NTF-06 slice A against PostgreSQL (skipped without Docker): the form request with its limit, honeypot and captcha,
 * the sensitive event and its {@code sendNow} subscriber, the Double opt-in (also two parallel uses), the Member's
 * one-click setting, the hand-over to NTF-07, the account deletion and the export. Every request comes from its own
 * client IP, so the in-memory limit of one test never reaches another.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@AutoConfigureMockMvc
@Import(NewsletterIT.Fakes.class)
@ExtendWith(OutputCaptureExtension.class)
class NewsletterIT extends PostgresTestBase {

    private static final String SUBSCRIBE = "/api/v1/public/newsletter/subscriptions";
    private static final String CONFIRM = "/api/v1/public/newsletter/confirmation";
    private static final String MINE = "/api/v1/me/newsletter";
    private static final String EMAIL_SUBSCRIBER = "notification.newsletter-confirmation-email";
    private static final String EVENT = "notification.newsletter.confirmation-requested";
    private static final AtomicInteger IPS = new AtomicInteger(1);

    static class RecordingSender implements EmailSender {
        final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();
        final AtomicBoolean failing = new AtomicBoolean();

        @Override
        public void send(OutgoingEmail email) {
            if (failing.get()) {
                throw new EmailSendException("SmtpFake (SMTP 451)", null);
            }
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

    /** The no-op port's behaviour unless a test refuses the check. */
    static class SwitchableCaptcha implements CaptchaVerifier {
        final AtomicBoolean refusing = new AtomicBoolean();

        @Override
        public boolean verify(String token, String clientIp) {
            return !refusing.get();
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        RecordingSender newsletterEmailSender() {
            return new RecordingSender();
        }

        @Bean
        @Primary
        FakeContacts newsletterMemberContacts() {
            return new FakeContacts();
        }

        @Bean
        @Primary
        SwitchableCaptcha newsletterCaptcha() {
            return new SwitchableCaptcha();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private RecordingSender sender;

    @Autowired
    private FakeContacts contacts;

    @Autowired
    private SwitchableCaptcha captcha;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private ConfirmSubscription confirmSubscription;

    @Autowired
    private NewsletterSubscribers subscribers;

    @Autowired
    private NotificationDataExporter exporter;

    @Autowired
    private ObjectMapper mapper;

    private TestTokens tokens;
    private String ip;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM notification.newsletter_subscribers");
        jdbc.update("DELETE FROM notification.outbox_events");
        jdbc.update("DELETE FROM notification.inbox_events");
        jdbc.update("DELETE FROM notification.email_deliveries");
        jdbc.update("DELETE FROM notification.daily_mail_count");
        sender.sent.clear();
        sender.failing.set(false);
        contacts.addresses.clear();
        captcha.refusing.set(false);
        tokens = new TestTokens(issuer);
        ip = "198.51.100." + IPS.getAndIncrement();
    }

    private ResultActions subscribe(String body) throws Exception {
        return mvc.perform(post(SUBSCRIBE)
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions subscribeAddress(String email) throws Exception {
        return subscribe("{\"email\":\"" + email + "\"}");
    }

    private ResultActions confirm(String token) throws Exception {
        return mvc.perform(
                post(CONFIRM).contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private List<EventEnvelope> outbox() throws Exception {
        var rows = jdbc.queryForList("SELECT id, event_type, event_version, payload::text AS payload, sensitive,"
                + " created_at FROM notification.outbox_events WHERE event_type = '" + EVENT + "' ORDER BY created_at");
        var list = new java.util.ArrayList<EventEnvelope>();
        for (var row : rows) {
            assertThat(row.get("sensitive")).isEqualTo(true);
            list.add(new EventEnvelope(
                    (UUID) row.get("id"),
                    EVENT,
                    ((Number) row.get("event_version")).intValue(),
                    ((java.sql.Timestamp) row.get("created_at")).toInstant(),
                    "notification",
                    mapper.readTree((String) row.get("payload"))));
        }
        return list;
    }

    private static String tokenOf(EventEnvelope event) {
        var link = event.payload().get("link").asText();
        return link.substring(link.indexOf("#token=") + "#token=".length());
    }

    private Map<String, Object> row(String email) {
        return jdbc.queryForMap("SELECT * FROM notification.newsletter_subscribers WHERE email = ?", email);
    }

    @Test
    void requestNewsletterSubscription_newAddress_202AndPendingRowAndSensitiveEventWithTheFragmentLink()
            throws Exception {
        subscribeAddress(" Ada@Example.TEST ")
                .andExpect(status().isAccepted())
                .andExpect(content().json("{}"))
                .andExpect(header().string("Cache-Control", "no-store"));

        var row = row("ada@example.test");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("source")).isEqualTo("form");
        assertThat(row.get("user_id")).isNull();
        var events = outbox();
        assertThat(events).hasSize(1);
        var payload = events.get(0).payload();
        assertThat(payload.get("subscriberId").asText()).isEqualTo(row.get("id").toString());
        assertThat(payload.get("email").asText()).isEqualTo("ada@example.test");
        assertThat(payload.get("link").asText())
                .matches("https://beta\\.example\\.test/subscribe/confirm#token=[A-Za-z0-9_-]{43}");
        assertThat(payload.get("expiresAt").asText()).isNotBlank();
        assertThat(row.get("confirm_token_hash")).isNotNull();
        assertThat(row.toString()).doesNotContain(tokenOf(events.get(0)));
    }

    @Test
    void requestNewsletterSubscription_everyAddressState_sameAnswerAndOnlyUnconfirmedGetAnEvent() throws Exception {
        subscribeAddress("ada@example.test").andExpect(status().isAccepted());
        confirm(tokenOf(outbox().get(0))).andExpect(status().isOk());

        subscribeAddress("ada@example.test")
                .andExpect(status().isAccepted())
                .andExpect(content().json("{}"));

        assertThat(outbox()).hasSize(1);
        assertThat(row("ada@example.test").get("status")).isEqualTo("CONFIRMED");
    }

    @Test
    void requestNewsletterSubscription_invalidAddressOrMissingField_400ValidationFailed() throws Exception {
        subscribeAddress("not-an-address")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        subscribe("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.newsletter_subscribers", Integer.class))
                .isZero();
    }

    @Test
    void requestNewsletterSubscription_fourthFromOneIp_429WithRetryAfter() throws Exception {
        subscribe("{\"email\":\"a@example.test\",\"website\":\"https://spam.example\"}")
                .andExpect(status().isAccepted());
        subscribeAddress("b@example.test").andExpect(status().isAccepted());
        subscribeAddress("c@example.test").andExpect(status().isAccepted());

        subscribeAddress("d@example.test")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));

        assertThat(jdbc.queryForList(
                        "SELECT email FROM notification.newsletter_subscribers ORDER BY email", String.class))
                .containsExactly("b@example.test", "c@example.test");
    }

    @Test
    void requestNewsletterSubscription_honeypotFilled_202AndNothingStored() throws Exception {
        subscribe("{\"email\":\"ada@example.test\",\"website\":\"https://spam.example\"}")
                .andExpect(status().isAccepted())
                .andExpect(content().json("{}"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.newsletter_subscribers", Integer.class))
                .isZero();
        assertThat(outbox()).isEmpty();
    }

    @Test
    void requestNewsletterSubscription_captchaRefused_400CaptchaFailed() throws Exception {
        captcha.refusing.set(true);

        subscribeAddress("ada@example.test")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));

        assertThat(outbox()).isEmpty();
    }

    @Test
    void confirmationEmail_event_sendsTheLinkAtOnceAndStoresNoLink() throws Exception {
        subscribeAddress("ada@example.test");
        var event = outbox().get(0);

        events.deliverTo(EMAIL_SUBSCRIBER, event);
        events.deliverTo(EMAIL_SUBSCRIBER, event);

        assertThat(sender.sent).hasSize(1);
        var email = sender.sent.get(0);
        assertThat(email.to()).isEqualTo("ada@example.test");
        assertThat(email.text()).contains(event.payload().get("link").asText()).contains("7 days");
        assertThat(email.html()).contains("/subscribe/confirm#token=");
        var delivery = jdbc.queryForMap("SELECT * FROM notification.email_deliveries");
        assertThat(delivery.get("template_code")).isEqualTo("NEWSLETTER_CONFIRM");
        assertThat(delivery.get("sensitive")).isEqualTo(true);
        assertThat(delivery.get("status")).isEqualTo("SENT");
        assertThat(delivery.get("variables")).isNull();
        assertThat(delivery.toString()).doesNotContain(tokenOf(event));
    }

    @Test
    void confirmationEmail_failedSend_throwsAndRecordsNothingSoTheRelayRetries() throws Exception {
        subscribeAddress("ada@example.test");
        var event = outbox().get(0);
        sender.failing.set(true);

        assertThatThrownBy(() -> events.deliverTo(EMAIL_SUBSCRIBER, event)).isInstanceOf(Exception.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.inbox_events", Integer.class))
                .isZero();
        sender.failing.set(false);
        events.deliverTo(EMAIL_SUBSCRIBER, event);
        assertThat(sender.sent).hasSize(1);
    }

    @Test
    void confirmNewsletterSubscription_validToken_200ThenTheSameToken400() throws Exception {
        subscribeAddress("ada@example.test");
        var token = tokenOf(outbox().get(0));

        confirm(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(header().string("Cache-Control", "no-store"));
        confirm(token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_TOKEN_INVALID"));

        var row = row("ada@example.test");
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(row.get("confirmed_at")).isNotNull();
        assertThat(row.get("confirm_token_hash")).isNull();
        assertThat(row.get("confirm_expires_at")).isNull();
    }

    @Test
    void confirmNewsletterSubscription_expiredOrUnknownToken_400TokenInvalid_blank400ValidationFailed()
            throws Exception {
        subscribeAddress("ada@example.test");
        var token = tokenOf(outbox().get(0));
        jdbc.update(
                "UPDATE notification.newsletter_subscribers SET confirm_expires_at = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(5)));

        confirm(token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_TOKEN_INVALID"));
        confirm("unknown-token")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_TOKEN_INVALID"));
        confirm("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(row("ada@example.test").get("status")).isEqualTo("PENDING");
    }

    @Test
    void confirmNewsletterSubscription_twoParallelUses_exactlyOneSucceeds() throws Exception {
        subscribeAddress("ada@example.test");
        var token = tokenOf(outbox().get(0));
        var start = new CountDownLatch(1);
        var successes = new AtomicInteger();
        var refusals = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (var i = 0; i < 2; i++) {
                pool.submit(() -> {
                    start.await();
                    try {
                        confirmSubscription.confirmNewsletterSubscription(token);
                        successes.incrementAndGet();
                    } catch (BusinessException refused) {
                        refusals.incrementAndGet();
                    }
                    return null;
                });
            }
            start.countDown();
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(refusals.get()).isEqualTo(1);
    }

    @Test
    void myNewsletter_withoutToken_401() throws Exception {
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(put(MINE).contentType(MediaType.APPLICATION_JSON).content("{\"subscribed\":true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void setMyNewsletterSubscription_verifiedMember_confirmedAtOnceAndLinksTheFormRow() throws Exception {
        var ada = UUID.randomUUID();
        contacts.addresses.put(ada, "ada@example.test");
        subscribeAddress("ada@example.test");

        mvc.perform(get(MINE).header("Authorization", member(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscribed").value(false))
                .andExpect(header().string("Cache-Control", "private, no-store"));
        mvc.perform(put(MINE)
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subscribed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscribed").value(true));
        mvc.perform(put(MINE)
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subscribed\":true}"))
                .andExpect(status().isOk());

        var row = row("ada@example.test");
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(row.get("user_id")).isEqualTo(ada);
        assertThat(row.get("source")).isEqualTo("form");
        assertThat(row.get("confirm_token_hash")).isNull();
        assertThat(row.get("version")).isEqualTo(1L);
        assertThat(outbox()).hasSize(1);
        mvc.perform(get(MINE).header("Authorization", member(ada)))
                .andExpect(jsonPath("$.subscribed").value(true));
    }

    @Test
    void setMyNewsletterSubscription_newAddressThenOff_memberRowThenUnsubscribed_otherMemberSeesNothing()
            throws Exception {
        var ada = UUID.randomUUID();
        var bob = UUID.randomUUID();
        contacts.addresses.put(ada, "ada@example.test");
        contacts.addresses.put(bob, "bob@example.test");
        mvc.perform(put(MINE)
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subscribed\":true}"))
                .andExpect(status().isOk());
        assertThat(row("ada@example.test").get("source")).isEqualTo("member");

        mvc.perform(get(MINE).header("Authorization", member(bob)))
                .andExpect(jsonPath("$.subscribed").value(false));
        for (var i = 0; i < 2; i++) {
            mvc.perform(put(MINE)
                            .header("Authorization", member(ada))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"subscribed\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.subscribed").value(false));
        }

        var row = row("ada@example.test");
        assertThat(row.get("status")).isEqualTo("UNSUBSCRIBED");
        assertThat(row.get("unsubscribed_at")).isNotNull();
    }

    @Test
    void setMyNewsletterSubscription_unverifiedMember_409_missingField_400() throws Exception {
        var cyd = UUID.randomUUID();

        mvc.perform(put(MINE)
                        .header("Authorization", member(cyd))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subscribed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_EMAIL_UNVERIFIED"));
        mvc.perform(put(MINE)
                        .header("Authorization", member(cyd))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void confirmedAfter_pages_confirmedOnlyInIdOrder() throws Exception {
        for (var name : List.of("a", "b", "c")) {
            var id = UUID.randomUUID();
            contacts.addresses.put(id, name + "@example.test");
            mvc.perform(put(MINE)
                            .header("Authorization", member(id))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"subscribed\":true}"))
                    .andExpect(status().isOk());
        }
        subscribeAddress("pending@example.test");

        var first = subscribers.confirmedAfter(null, 2);
        var second = subscribers.confirmedAfter(first.get(1).id(), 2);

        assertThat(first).hasSize(2);
        assertThat(second).hasSize(1);
        assertThat(first.get(0).id()).isLessThan(first.get(1).id());
        assertThat(List.of(
                        first.get(0).email(),
                        first.get(1).email(),
                        second.get(0).email()))
                .containsExactlyInAnyOrder("a@example.test", "b@example.test", "c@example.test");
    }

    @Test
    void accountDeletion_andExport_coverTheLinkedRowOnly() throws Exception {
        var ada = UUID.randomUUID();
        contacts.addresses.put(ada, "ada@example.test");
        mvc.perform(put(MINE)
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subscribed\":true}"))
                .andExpect(status().isOk());
        subscribeAddress("bob@example.test");

        var json = mapper.writeValueAsString(exporter.export(ada));
        assertThat(json).contains("\"newsletter\"").contains("CONFIRMED").doesNotContain("bob@");

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var deleted =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo("notification.account-deletion", deleted);
        events.deliverTo("notification.account-deletion", deleted);

        assertThat(jdbc.queryForList("SELECT email FROM notification.newsletter_subscribers", String.class))
                .containsExactly("bob@example.test");
    }

    @Test
    void newsletterRequests_logs_neverHoldTheAddressOrTheToken(CapturedOutput output) throws Exception {
        subscribeAddress("secret-ada@example.test");
        var token = tokenOf(outbox().get(0));
        events.deliverTo(EMAIL_SUBSCRIBER, outbox().get(0));
        confirm(token);

        assertThat(output.getAll()).doesNotContain("secret-ada").doesNotContain(token);
    }
}
