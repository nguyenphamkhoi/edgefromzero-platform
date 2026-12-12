package com.edgefromzero.notification.newsletter.kitimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.newsletter.application.ConfirmedSubscriber;
import com.edgefromzero.notification.newsletter.application.NewsletterSubscriberStore;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * MIG-04 against PostgreSQL (skipped without Docker): the dry run and the import with their counts, the merge rules with
 * existing rows, the second run, the audit entry, no email, the hand-over to NTF-07's recipient query, and the endpoint's
 * refusals. Other test classes leave subscribers in the shared database, so every test uses its own address prefix and
 * asserts only on those rows.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class KitImportIT extends PostgresTestBase {

    private static final String IMPORT = "/api/v1/admin/newsletter/subscribers/import";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private NewsletterSubscriberStore subscribers;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID admin;
    private String prefix;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        admin = UUID.randomUUID();
        prefix = "mig04-" + UUID.randomUUID().toString().substring(0, 8);
    }

    // helpers

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String address(String name) {
        return prefix + "-" + name + "@example.test";
    }

    private ResultActions upload(String csv, boolean dryRun, boolean assumeConfirmed, String token) throws Exception {
        return upload(csv.getBytes(StandardCharsets.UTF_8), dryRun, assumeConfirmed, token);
    }

    private ResultActions upload(byte[] content, boolean dryRun, boolean assumeConfirmed, String token)
            throws Exception {
        return mvc.perform(multipart(IMPORT)
                .file(new MockMultipartFile("file", "subscribers.csv", "text/csv", content))
                .param("dryRun", String.valueOf(dryRun))
                .param("assumeConfirmed", String.valueOf(assumeConfirmed))
                .header("Authorization", token));
    }

    private ResultActions upload(String csv, boolean dryRun) throws Exception {
        return upload(csv, dryRun, false, adminToken());
    }

    private UUID existing(String name, String status) {
        var id = Ids.newId();
        var now = Timestamp.from(clock.instant());
        var pending = "PENDING".equals(status);
        jdbc.update(
                "INSERT INTO notification.newsletter_subscribers (id, email, status, source, confirmed_at,"
                        + " unsubscribed_at, confirm_token_hash, confirm_expires_at, created_at, updated_at,"
                        + " created_by, updated_by) VALUES (?, ?, ?, 'form', ?, ?, ?, ?, ?, ?, 'test', 'test')",
                id,
                address(name),
                status,
                "CONFIRMED".equals(status) ? now : null,
                "UNSUBSCRIBED".equals(status) ? now : null,
                pending ? "a".repeat(64) : null,
                pending ? Timestamp.from(clock.instant().plus(7, ChronoUnit.DAYS)) : null,
                now,
                now);
        return id;
    }

    private Map<String, Object> row(String name) {
        return jdbc.queryForMap(
                "SELECT id, status, source, confirmed_at, unsubscribed_at, confirm_token_hash, created_by, updated_by"
                        + " FROM notification.newsletter_subscribers WHERE email = ?",
                address(name));
    }

    private int rowsOfPrefix() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.newsletter_subscribers WHERE email LIKE ?",
                Integer.class,
                prefix + "-%");
    }

    private List<String> auditEntries() {
        return jdbc.queryForList(
                "SELECT payload::text FROM notification.outbox_events WHERE payload->>'action' = 'newsletter.imported'"
                        + " AND payload->>'actorId' = ?",
                String.class,
                admin.toString());
    }

    /** The CSV of the main fixture: every Kit state, an invalid row, an unknown status and a duplicate. */
    private String fixture() {
        return "first_name,email,status,created_at\n"
                + "Al," + address("a") + ",active,2021-03-04T10:00:00Z\n"
                + "Bo," + address("b") + ",unsubscribed,2021-03-05\n"
                + "Cy," + address("c") + ",cold,\n"
                + "Di," + address("d") + ",unconfirmed,\n"
                + "Ed,not-an-address,active,\n"
                + "Fy," + address("f") + ",deleted,\n"
                + "Al," + address("a").toUpperCase() + ",active,2020-01-01\n";
    }

    // dry run and import

    @Test
    void importKitSubscribers_dryRun_countsAndStoresNothing() throws Exception {
        upload(fixture(), true)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.rows").value(7))
                .andExpect(jsonPath("$.confirmedCreated").value(2))
                .andExpect(jsonPath("$.unsubscribedCreated").value(1))
                .andExpect(jsonPath("$.pendingUpgraded").value(0))
                .andExpect(jsonPath("$.existingUnchanged").value(0))
                .andExpect(jsonPath("$.skippedUnconfirmed").value(1))
                .andExpect(jsonPath("$.duplicatesMerged").value(1))
                .andExpect(jsonPath("$.refusedCount").value(2))
                .andExpect(jsonPath("$.refused[0].line").value(6))
                .andExpect(jsonPath("$.refused[0].reason").value("The email address is not valid."))
                .andExpect(jsonPath("$.refused[1].line").value(7));

        assertThat(rowsOfPrefix()).isZero();
        assertThat(auditEntries()).isEmpty();
    }

    @Test
    void importKitSubscribers_import_kitRowsAuditNoEmailAndSecondRunUnchanged() throws Exception {
        var before = clock.instant();
        var body = upload(fixture(), false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(false))
                .andExpect(jsonPath("$.confirmedCreated").value(2))
                .andExpect(jsonPath("$.unsubscribedCreated").value(1))
                .andExpect(jsonPath("$.existingUnchanged").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body).doesNotContain(prefix);

        var a = row("a");
        assertThat(a)
                .containsEntry("status", "CONFIRMED")
                .containsEntry("source", "kit")
                .containsEntry("created_by", admin.toString());
        assertThat(((Timestamp) a.get("confirmed_at")).toInstant()).isEqualTo(Instant.parse("2020-01-01T00:00:00Z"));
        var b = row("b");
        assertThat(b).containsEntry("status", "UNSUBSCRIBED").containsEntry("source", "kit");
        assertThat(b.get("confirmed_at")).isNull();
        assertThat(((Timestamp) b.get("unsubscribed_at")).toInstant()).isAfterOrEqualTo(before.minusSeconds(1));
        assertThat(((Timestamp) row("c").get("confirmed_at")).toInstant()).isAfterOrEqualTo(before.minusSeconds(1));
        assertThat(rowsOfPrefix()).isEqualTo(3);

        var audit = auditEntries();
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0)).doesNotContain(prefix);
        var entry = json.readTree(audit.get(0));
        assertThat(entry.get("targetType").asText()).isEqualTo("newsletter-import");
        assertThat(UUID.fromString(entry.get("targetId").asText())).isNotNull();
        assertThat(entry.get("after").get("confirmedCreated").asInt()).isEqualTo(2);
        assertThat(entry.get("after").get("refusedCount").asInt()).isEqualTo(2);

        var deliveries = jdbc.queryForObject(
                "SELECT count(*) FROM notification.email_deliveries WHERE to_address LIKE ?",
                Integer.class,
                prefix + "-%");
        assertThat(deliveries).isZero();

        upload(fixture(), false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedCreated").value(0))
                .andExpect(jsonPath("$.unsubscribedCreated").value(0))
                .andExpect(jsonPath("$.pendingUpgraded").value(0))
                .andExpect(jsonPath("$.existingUnchanged").value(3));
        assertThat(rowsOfPrefix()).isEqualTo(3);
    }

    @Test
    void importKitSubscribers_existingRows_pendingTakesKitStateOthersKept_dryRunCountsTheSame() throws Exception {
        existing("p1", "PENDING");
        existing("p2", "PENDING");
        var confirmed = existing("ok", "CONFIRMED");
        var left = existing("gone", "UNSUBSCRIBED");
        var csv = "email,status,created_at\n"
                + address("p1") + ",active,2022-02-02\n"
                + address("p2") + ",complained,\n"
                + address("ok") + ",unsubscribed,\n"
                + address("gone") + ",active,\n";

        for (var dryRun : List.of(true, false)) {
            upload(csv, dryRun)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingUpgraded").value(2))
                    .andExpect(jsonPath("$.existingUnchanged").value(2))
                    .andExpect(jsonPath("$.confirmedCreated").value(0))
                    .andExpect(jsonPath("$.unsubscribedCreated").value(0));
        }

        var p1 = row("p1");
        assertThat(p1)
                .containsEntry("status", "CONFIRMED")
                .containsEntry("source", "form")
                .containsEntry("updated_by", admin.toString());
        assertThat(p1.get("confirm_token_hash")).isNull();
        assertThat(((Timestamp) p1.get("confirmed_at")).toInstant()).isEqualTo(Instant.parse("2022-02-02T00:00:00Z"));
        var p2 = row("p2");
        assertThat(p2).containsEntry("status", "UNSUBSCRIBED");
        assertThat(p2.get("confirm_token_hash")).isNull();
        assertThat(p2.get("unsubscribed_at")).isNotNull();
        assertThat(row("ok")).containsEntry("status", "CONFIRMED").containsEntry("updated_by", "test");
        assertThat(row("gone")).containsEntry("status", "UNSUBSCRIBED").containsEntry("updated_by", "test");
        assertThat(List.of(row("ok").get("id"), row("gone").get("id"))).containsExactly(confirmed, left);
    }

    @Test
    void importKitSubscribers_imported_issueRecipientsHoldConfirmedNeverUnsubscribed() throws Exception {
        upload(fixture(), false).andExpect(status().isOk());

        var recipients = new ArrayList<UUID>();
        UUID after = null;
        List<ConfirmedSubscriber> page;
        do {
            page = subscribers.confirmedAfter(after, 1000);
            page.stream()
                    .filter(s -> s.email().startsWith(prefix))
                    .map(ConfirmedSubscriber::id)
                    .forEach(recipients::add);
            after = page.isEmpty() ? after : page.get(page.size() - 1).id();
        } while (page.size() == 1000);

        assertThat(recipients).containsExactlyInAnyOrder((UUID) row("a").get("id"), (UUID) row("c").get("id"));
    }

    @Test
    void importKitSubscribers_noStatusColumn_400UnlessAssumeConfirmed() throws Exception {
        var csv = "email,first_name\n" + address("x") + ",Xa\n";

        upload(csv, true, false, adminToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_IMPORT_INVALID"));
        upload(csv, false, true, adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedCreated").value(1));
        assertThat(row("x")).containsEntry("status", "CONFIRMED");
    }

    // refusals

    @Test
    void importKitSubscribers_noEmailColumnOrNotCsv_400Invalid() throws Exception {
        upload("name,status\nAl,active\n", true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_IMPORT_INVALID"));
        upload(new byte[] {'P', 'K', 3, 4, 0, (byte) 0xff}, true, true, adminToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_IMPORT_INVALID"));
    }

    @Test
    void importKitSubscribers_moreThan50000Rows_400TooLargeNothingStored() throws Exception {
        var csv = new StringBuilder("email\n");
        for (var i = 0; i <= 50_000; i++) {
            csv.append(prefix).append('-').append(i).append("@example.test\n");
        }

        upload(csv.toString(), false, true, adminToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NEWSLETTER_IMPORT_TOO_LARGE"));
        assertThat(rowsOfPrefix()).isZero();
    }

    @Test
    void importKitSubscribers_moderatorMemberOrAdminWithoutMfa_403() throws Exception {
        var csv = "email\n" + address("m") + "\n";
        for (var token : List.of(
                tokens.of(admin, true, true, Role.MEMBER, Role.MODERATOR),
                tokens.of(admin, true, true, Role.MEMBER),
                tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))) {
            upload(csv, false, true, "Bearer " + token).andExpect(status().isForbidden());
        }
        assertThat(rowsOfPrefix()).isZero();
    }

    @Test
    void importKitSubscribers_noFile_400ValidationFailed() throws Exception {
        mvc.perform(multipart(IMPORT).param("dryRun", "true").header("Authorization", adminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void importKitSubscribers_fileOver10Mb_413() throws Exception {
        var content = new byte[10 * 1024 * 1024 + 1];
        Arrays.fill(content, (byte) 'a');

        upload(content, true, true, adminToken()).andExpect(status().isPayloadTooLarge());
    }
}
