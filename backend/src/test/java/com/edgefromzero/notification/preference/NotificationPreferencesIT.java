package com.edgefromzero.notification.preference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.EmailSenderRound;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.facade.NotificationDataExporter;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.domain.UnsubscribeTokenSecret;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NTF-04 slice A against PostgreSQL (skipped without Docker): the channel decision inside the unchanged {@code notify},
 * the email deliveries with their unsubscribe scope, the sender's fresh token and headers per email (also for the
 * digest and newsletter scopes of NTF-05 and NTF-07), the one-click endpoint, the preference endpoints with their cases,
 * the masked log, the ban subscriber, the account deletion and the export.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@AutoConfigureMockMvc
@Import(NotificationPreferencesIT.Fakes.class)
@ExtendWith(OutputCaptureExtension.class)
class NotificationPreferencesIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/me/notification-preferences";
    private static final String UNSUBSCRIBE = "/api/v1/public/unsubscribe/";
    private static final String LINK = "/forum/t/12/stops-and-targets#reply-3";
    private static final Pattern HEADER_TOKEN =
            Pattern.compile("^<https://beta\\.example\\.test/api/v1/public/unsubscribe/([A-Za-z0-9_-]{43})>$");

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

    /** The identity facade, faked: the addresses this test gives (a missing id has no verified, live address). */
    static class FakeContacts implements MemberContacts {
        final Map<UUID, String> addresses = new ConcurrentHashMap<>();
        final List<Set<UUID>> calls = new CopyOnWriteArrayList<>();

        @Override
        public Map<UUID, String> emailsOf(Set<UUID> ids) {
            calls.add(ids);
            var found = new java.util.HashMap<UUID, String>();
            ids.stream().filter(addresses::containsKey).forEach(id -> found.put(id, addresses.get(id)));
            return found;
        }

        @Override
        public List<Contact> verifiedMembers(UUID afterId, int limit) {
            return List.of();
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        RecordingSender preferencesEmailSender() {
            return new RecordingSender();
        }

        @Bean
        @Primary
        FakeContacts preferencesMemberContacts() {
            return new FakeContacts();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Notifications notifications;

    @Autowired
    private EmailDeliveryService emails;

    @Autowired
    private EmailSenderRound round;

    @Autowired
    private RecordingSender sender;

    @Autowired
    private FakeContacts contacts;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private NotificationDataExporter exporter;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private ObjectMapper mapper;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID cyd;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM notification.email_deliveries");
        jdbc.update("DELETE FROM notification.daily_mail_count");
        jdbc.update("DELETE FROM notification.notifications");
        jdbc.update("DELETE FROM notification.preferences");
        jdbc.update("DELETE FROM notification.unsubscribe_tokens");
        jdbc.update("DELETE FROM notification.inbox_events");
        sender.sent.clear();
        sender.failing.set(false);
        contacts.addresses.clear();
        contacts.calls.clear();
        tokens = new TestTokens(issuer);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
        cyd = UUID.randomUUID();
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String moderator(UUID id) {
        return "Bearer " + tokens.of(id, true, true, Role.MODERATOR);
    }

    private void setChannel(UUID member, String type, String channel) throws Exception {
        mvc.perform(put(BASE + "/" + type)
                        .header("Authorization", member(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"" + channel + "\"}"))
                .andExpect(status().isOk());
    }

    private int notify(Set<UUID> recipients, NotificationType type, UUID event) {
        return transactions.execute(s -> notifications.notify(recipients, type, "Ada mentioned you", LINK, event));
    }

    private int rowsOf(UUID member) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.notifications WHERE user_id = ?", Integer.class, member);
    }

    private List<Map<String, Object>> deliveriesOf(UUID member) {
        return jdbc.queryForList(
                "SELECT template_code, priority, status, unsubscribe_type, unsubscribe_subscriber_id,"
                        + " variables::text AS variables FROM notification.email_deliveries WHERE user_id = ?",
                member);
    }

    private String channelOf(UUID member, String type) {
        var rows = jdbc.queryForList(
                "SELECT channel FROM notification.preferences WHERE user_id = ? AND type = ?",
                String.class,
                member,
                type);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String tokenOf(OutgoingEmail email) {
        var matcher = HEADER_TOKEN.matcher(email.headers().get("List-Unsubscribe"));
        assertThat(matcher.matches()).isTrue();
        return matcher.group(1);
    }

    /** With a scope: a NOTIFY_* template (its unsubscribeUrl comes from the sender); without: an account template. */
    private void enqueue(UUID user, EmailPriority priority, DeliveryScope scope) {
        transactions.executeWithoutResult(s -> {
            if (scope == null) {
                emails.enqueue(
                        "member@example.test",
                        user,
                        "ACCOUNT_EMAIL_CHANGE_NOTICE",
                        Map.of("displayName", "Ada", "newEmailMasked", "a***@example.test"),
                        priority);
            } else {
                emails.enqueue(
                        "member@example.test",
                        user,
                        "NOTIFY_MENTION",
                        Map.of("title", "Weekly digest", "link", "https://beta.example.test/", "preferencesUrl", "x"),
                        priority,
                        scope);
            }
        });
    }

    private void pendingDelivery(UUID user, String priority, String status) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables, sensitive,"
                        + " priority, status, attempts, next_attempt_at, created_at)"
                        + " VALUES (?, 'm@example.test', ?, 'NOTIFY_MENTION', '{}'::jsonb, FALSE, ?, ?, 0, ?, ?)",
                UUID.randomUUID(),
                user,
                priority,
                status,
                now,
                now);
    }

    // the channel decision inside notify (hand-over from NTF-01)

    @Test
    void notify_unchangedSignature_inAppRowOnly_emailRowAndDelivery_offNothing() throws Exception {
        setChannel(ada, "MENTION", "IN_APP");
        setChannel(cyd, "MENTION", "OFF");
        contacts.addresses.put(ada, "ada@example.test");
        contacts.addresses.put(bob, "bob@example.test");

        var written = notify(Set.of(ada, bob, cyd), NotificationType.MENTION, UUID.randomUUID());

        assertThat(written).isEqualTo(2);
        assertThat(rowsOf(ada)).isEqualTo(1);
        assertThat(deliveriesOf(ada)).isEmpty();
        assertThat(rowsOf(cyd)).isZero();
        assertThat(deliveriesOf(cyd)).isEmpty();
        assertThat(rowsOf(bob)).isEqualTo(1);
        var delivery = deliveriesOf(bob).get(0);
        assertThat(delivery.get("template_code")).isEqualTo("NOTIFY_MENTION");
        assertThat(delivery.get("priority")).isEqualTo("NOTIFICATION");
        assertThat(delivery.get("status")).isEqualTo("PENDING");
        assertThat(delivery.get("unsubscribe_type")).isEqualTo("MENTION");
        assertThat(delivery.get("unsubscribe_subscriber_id")).isNull();
        var variables = mapper.readTree((String) delivery.get("variables"));
        assertThat(variables.get("title").asText()).isEqualTo("Ada mentioned you");
        assertThat(variables.get("link").asText()).isEqualTo("https://beta.example.test" + LINK);
        assertThat(variables.get("preferencesUrl").asText()).isEqualTo("https://beta.example.test/account/preferences");
        assertThat(variables.has("unsubscribeUrl")).isFalse();
        assertThat(contacts.calls).containsExactly(Set.of(bob));
    }

    @Test
    void notify_digestChannel_writesTheRowOnly_sameEventTwiceNoSecondEmail() {
        contacts.addresses.put(ada, "ada@example.test");
        contacts.addresses.put(bob, "bob@example.test");
        var event = UUID.randomUUID();

        notify(Set.of(ada), NotificationType.REPLY_IN_WATCHED, event);
        notify(Set.of(bob), NotificationType.MENTION, event);
        notify(Set.of(bob), NotificationType.MENTION, event);

        assertThat(rowsOf(ada)).isEqualTo(1);
        assertThat(deliveriesOf(ada)).isEmpty();
        assertThat(deliveriesOf(bob)).hasSize(1);
    }

    @Test
    void notify_emailWithoutAnAddress_writesTheRowOnly() {
        notify(Set.of(ada), NotificationType.MENTION, UUID.randomUUID());

        assertThat(rowsOf(ada)).isEqualTo(1);
        assertThat(deliveriesOf(ada)).isEmpty();
    }

    // the sender: a fresh token per email, the headers and the body link

    @Test
    void sender_notificationEmail_carriesAFreshTokenInTheHeadersAndBodyLink_andStoresOnlyItsHash() throws Exception {
        contacts.addresses.put(bob, "bob@example.test");
        notify(Set.of(bob), NotificationType.MENTION, UUID.randomUUID());

        assertThat(round.runRound()).isEqualTo(1);

        var email = sender.sent.get(0);
        assertThat(email.to()).isEqualTo("bob@example.test");
        assertThat(email.headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        var token = tokenOf(email);
        assertThat(email.text())
                .contains("https://beta.example.test/unsubscribe#token=" + token)
                .contains("https://beta.example.test/account/preferences")
                .contains("https://beta.example.test" + LINK);
        assertThat(email.html()).contains("https://beta.example.test/unsubscribe#token=" + token);
        var stored = jdbc.queryForMap("SELECT * FROM notification.unsubscribe_tokens");
        assertThat(stored.get("token_hash")).isEqualTo(UnsubscribeTokenSecret.hash(token));
        assertThat(stored.get("user_id")).isEqualTo(bob);
        assertThat(stored.get("type")).isEqualTo("MENTION");
        assertThat(stored.get("subscriber_id")).isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.email_deliveries WHERE variables::text LIKE ?",
                        Integer.class,
                        "%" + token + "%"))
                .isZero();
    }

    @Test
    void sender_retry_issuesAnotherToken_andBothKeepWorking() throws Exception {
        contacts.addresses.put(bob, "bob@example.test");
        notify(Set.of(bob), NotificationType.MENTION, UUID.randomUUID());
        sender.failing.set(true);
        round.runRound();
        jdbc.update("UPDATE notification.email_deliveries SET next_attempt_at = ?", Timestamp.from(Instant.now()));
        sender.failing.set(false);

        round.runRound();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.unsubscribe_tokens", Integer.class))
                .isEqualTo(2);
        mvc.perform(post(UNSUBSCRIBE + tokenOf(sender.sent.get(0)))).andExpect(status().isOk());
        assertThat(channelOf(bob, "MENTION")).isEqualTo("OFF");
    }

    @Test
    void sender_digestAndNewsletterScopes_getHeadersAndTokensWithoutMoreCode() {
        var subscriber = UUID.randomUUID();
        enqueue(ada, EmailPriority.DIGEST, DeliveryScope.digest());
        enqueue(null, EmailPriority.NEWSLETTER, DeliveryScope.newsletter(subscriber));

        assertThat(round.runRound()).isEqualTo(2);

        assertThat(sender.sent).allSatisfy(email -> {
            assertThat(email.headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
            assertThat(email.text()).contains("https://beta.example.test/unsubscribe#token=" + tokenOf(email));
        });
        var scopes = jdbc.queryForList("SELECT user_id, type, subscriber_id FROM notification.unsubscribe_tokens");
        assertThat(scopes)
                .anySatisfy(row -> {
                    assertThat(row.get("user_id")).isEqualTo(ada);
                    assertThat(row.get("type")).isEqualTo("DIGEST");
                })
                .anySatisfy(row -> {
                    assertThat(row.get("subscriber_id")).isEqualTo(subscriber);
                    assertThat(row.get("user_id")).isNull();
                });
    }

    @Test
    void sender_deliveryWithoutScopeOrAccountEmail_carriesNoHeaders() {
        enqueue(ada, EmailPriority.ACCOUNT, null);
        enqueue(ada, EmailPriority.NOTIFICATION, null);

        round.runRound();

        assertThat(sender.sent)
                .hasSize(2)
                .allSatisfy(email -> assertThat(email.headers()).isEmpty());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.unsubscribe_tokens", Integer.class))
                .isZero();
    }

    @Test
    void enqueue_scopeOnAnAccountEmailOrWithoutTheMember_isRefused_andTheTableChecksIt() {
        assertThatThrownBy(() -> enqueue(ada, EmailPriority.ACCOUNT, DeliveryScope.digest()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> enqueue(null, EmailPriority.DIGEST, DeliveryScope.digest()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, priority,"
                                + " status, next_attempt_at, created_at, unsubscribe_type) VALUES (?, 'x@example.test',"
                                + " ?, 'NOTIFY_MENTION', 'NEWSLETTER', 'PENDING', now(), now(), 'NEWSLETTER')",
                        UUID.randomUUID(),
                        ada))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // the one-click endpoint

    @Test
    void unsubscribe_tokenFromTheHeader_oneClickBody_turnsTheTypeOff_andTheNextNotifyWritesNothing() throws Exception {
        contacts.addresses.put(bob, "bob@example.test");
        notify(Set.of(bob), NotificationType.MENTION, UUID.randomUUID());
        round.runRound();
        var token = tokenOf(sender.sent.get(0));

        mvc.perform(post(UNSUBSCRIBE + token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andExpect(status().isOk())
                .andExpect(content().json("{}", true))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post(UNSUBSCRIBE + token)).andExpect(status().isOk());

        assertThat(channelOf(bob, "MENTION")).isEqualTo("OFF");
        assertThat(notify(Set.of(bob), NotificationType.MENTION, UUID.randomUUID()))
                .isZero();
        assertThat(deliveriesOf(bob)).hasSize(1);
    }

    @Test
    void unsubscribe_digestToken_turnsEveryDigestTypeOff() throws Exception {
        setChannel(ada, "ANSWER_ACCEPTED", "DIGEST");
        enqueue(ada, EmailPriority.DIGEST, DeliveryScope.digest());
        round.runRound();

        mvc.perform(post(UNSUBSCRIBE + tokenOf(sender.sent.get(0)))).andExpect(status().isOk());

        assertThat(channelOf(ada, "ANSWER_ACCEPTED")).isEqualTo("OFF");
        assertThat(channelOf(ada, "REPLY_IN_WATCHED")).isEqualTo("OFF");
        assertThat(channelOf(ada, "NEW_POST")).isEqualTo("OFF");
        assertThat(channelOf(ada, "MENTION")).isNull();
    }

    @Test
    void unsubscribe_unknownToken_answersTheSameAndChangesNothing() throws Exception {
        mvc.perform(post(UNSUBSCRIBE + UnsubscribeTokenSecret.generate().raw())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andExpect(status().isOk())
                .andExpect(content().json("{}", true));
        mvc.perform(post(UNSUBSCRIBE + "x"))
                .andExpect(status().isOk())
                .andExpect(content().json("{}", true));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.preferences", Integer.class))
                .isZero();
    }

    @Test
    void unsubscribe_requestLogs_neverHoldTheToken(CapturedOutput output) throws Exception {
        var token = UnsubscribeTokenSecret.generate().raw();

        mvc.perform(post(UNSUBSCRIBE + token)).andExpect(status().isOk());
        mvc.perform(get(UNSUBSCRIBE + token)).andExpect(status().is4xxClientError());

        assertThat(output.getAll()).doesNotContain(token);
    }

    // the preference endpoints

    @Test
    void list_member_hasTheDefaultsAndNoModerationQueue() throws Exception {
        mvc.perform(get(BASE).header("Authorization", member(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].type").value("REPLY_IN_WATCHED"))
                .andExpect(jsonPath("$[0].channel").value("DIGEST"))
                .andExpect(jsonPath("$[1].channel").value("EMAIL"))
                .andExpect(jsonPath("$[4].type").value("NEW_POST"))
                .andExpect(jsonPath("$[4].allowedChannels.length()").value(2))
                .andExpect(jsonPath("$[?(@.type == 'MODERATION_QUEUE')]").isEmpty());
    }

    @Test
    void list_moderator_includesTheModerationQueue() throws Exception {
        mvc.perform(get(BASE).header("Authorization", moderator(ada)))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[?(@.type == 'MODERATION_QUEUE')].channel").value("IN_APP"));
    }

    @Test
    void set_success_returnsTheRow_andOnlyTheMembersOwnRowChanges() throws Exception {
        mvc.perform(put(BASE + "/MENTION")
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"DIGEST\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("MENTION"))
                .andExpect(jsonPath("$.channel").value("DIGEST"))
                .andExpect(jsonPath("$.defaultChannel").value("EMAIL"));

        mvc.perform(get(BASE).header("Authorization", member(ada)))
                .andExpect(jsonPath("$[1].channel").value("DIGEST"));
        mvc.perform(get(BASE).header("Authorization", member(bob)))
                .andExpect(jsonPath("$[1].channel").value("EMAIL"));
    }

    @Test
    void set_missingOrUnknownChannel_isBadRequest() throws Exception {
        mvc.perform(put(BASE + "/MENTION")
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(put(BASE + "/MENTION")
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"LOUD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        assertThat(channelOf(ada, "MENTION")).isNull();
    }

    @Test
    void set_newPostByEmail_isChannelNotAllowed() throws Exception {
        mvc.perform(put(BASE + "/NEW_POST")
                        .header("Authorization", member(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANNEL_NOT_ALLOWED"));
    }

    @Test
    void set_unknownTypeOrModerationQueueWithoutThePermission_isNotFound() throws Exception {
        for (var type : List.of("NOPE", "RULE_ALERT", "MODERATION_QUEUE")) {
            mvc.perform(put(BASE + "/" + type)
                            .header("Authorization", member(ada))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"channel\":\"OFF\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        mvc.perform(put(BASE + "/MODERATION_QUEUE")
                        .header("Authorization", moderator(ada))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void endpoints_withoutAToken_areUnauthenticated() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(put(BASE + "/MENTION")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"OFF\"}"))
                .andExpect(status().isUnauthorized());
    }

    // the ban, the account deletion and the export

    private EventEnvelope banned(UUID user) {
        var payload = mapper.createObjectNode().put("userId", user.toString()).putNull("until");
        return new EventEnvelope(UUID.randomUUID(), "identity.user.banned", 1, Instant.now(), "identity", payload);
    }

    private List<String> statusesOf(UUID user, String priority) {
        return jdbc.queryForList(
                "SELECT status FROM notification.email_deliveries WHERE user_id = ? AND priority = ? ORDER BY status",
                String.class,
                user,
                priority);
    }

    @Test
    void banned_discardsPendingNonAccountDeliveries_once() {
        pendingDelivery(ada, "NOTIFICATION", "PENDING");
        pendingDelivery(ada, "DIGEST", "PENDING");
        pendingDelivery(ada, "NEWSLETTER", "SENT");
        pendingDelivery(ada, "ACCOUNT", "PENDING");
        pendingDelivery(bob, "NOTIFICATION", "PENDING");
        var event = banned(ada);

        events.deliverTo("notification.ban-mail-stop", event);
        pendingDelivery(ada, "NOTIFICATION", "PENDING");
        events.deliverTo("notification.ban-mail-stop", event);

        assertThat(statusesOf(ada, "NOTIFICATION")).containsExactly("DISCARDED", "PENDING");
        assertThat(statusesOf(ada, "DIGEST")).containsExactly("DISCARDED");
        assertThat(statusesOf(ada, "NEWSLETTER")).containsExactly("SENT");
        assertThat(statusesOf(ada, "ACCOUNT")).containsExactly("PENDING");
        assertThat(statusesOf(bob, "NOTIFICATION")).containsExactly("PENDING");
    }

    @Test
    void deleted_erasesTheMembersPreferencesAndTokens() throws Exception {
        setChannel(ada, "MENTION", "OFF");
        setChannel(bob, "MENTION", "OFF");
        enqueue(ada, EmailPriority.DIGEST, DeliveryScope.digest());
        enqueue(bob, EmailPriority.DIGEST, DeliveryScope.digest());
        round.runRound();
        var payload = mapper.createObjectNode().put("userId", ada.toString());

        events.deliverTo(
                "notification.account-deletion",
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload));

        assertThat(channelOf(ada, "MENTION")).isNull();
        assertThat(channelOf(bob, "MENTION")).isEqualTo("OFF");
        assertThat(jdbc.queryForList("SELECT user_id FROM notification.unsubscribe_tokens", UUID.class))
                .containsExactly(bob);
    }

    @Test
    void export_holdsTheMembersPreferences() throws Exception {
        setChannel(ada, "NEW_POST", "OFF");

        var json = mapper.writeValueAsString(exporter.export(ada));

        assertThat(json).contains("\"preferences\"").contains("NEW_POST").contains("OFF");
    }
}
