package com.edgefromzero.notification.inapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.notification.inapp.application.NotificationCleanup;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NTF-01 slice A against PostgreSQL (skipped without Docker): {@code notify} in the caller's transaction and once per
 * source event (also from two threads at once), the four endpoints with their cases, the link check in the table and
 * the 180-day clean-up.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class NotificationsIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/me/notifications";
    private static final String LINK = "/forum/t/12/stops-and-targets#reply-3";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Notifications notifications;

    @Autowired
    private NotificationCleanup cleanup;

    @Autowired
    private TransactionTemplate transactions;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    private String bearer(UUID member) {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private int notifyInTransaction(Set<UUID> recipients, NotificationType type, String title, UUID event) {
        return transactions.execute(status -> notifications.notify(recipients, type, title, LINK, event));
    }

    private UUID idOf(UUID member, String title) {
        return jdbc.queryForObject(
                "SELECT id FROM notification.notifications WHERE user_id = ? AND title = ?", UUID.class, member, title);
    }

    private int rowsOf(UUID member) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.notifications WHERE user_id = ?", Integer.class, member);
    }

    // notify

    @Test
    void notify_inTransaction_writesOneRowPerRecipient_sameEventAgainWritesNothing() {
        var event = UUID.randomUUID();

        var first = notifyInTransaction(Set.of(ada, bob), NotificationType.MENTION, "You were mentioned", event);
        var again = notifyInTransaction(Set.of(ada, bob), NotificationType.MENTION, "You were mentioned", event);

        assertThat(first).isEqualTo(2);
        assertThat(again).isZero();
        var row = jdbc.queryForMap("SELECT * FROM notification.notifications WHERE user_id = ?", ada);
        assertThat(row.get("type")).isEqualTo("MENTION");
        assertThat(row.get("link")).isEqualTo(LINK);
        assertThat(row.get("read_at")).isNull();
        assertThat(row.get("source_event_id")).isEqualTo(event);
        assertThat(row.get("created_by")).isEqualTo("system");
    }

    @Test
    void notify_withoutTransaction_isRefused() {
        assertThatThrownBy(
                        () -> notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, UUID.randomUUID()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(rowsOf(ada)).isZero();
    }

    @Test
    void notify_callerRollsBack_leavesNoRow() {
        transactions.executeWithoutResult(status -> {
            notifications.notify(Set.of(ada), NotificationType.MENTION, "x", LINK, UUID.randomUUID());
            status.setRollbackOnly();
        });

        assertThat(rowsOf(ada)).isZero();
    }

    @Test
    void notify_sameEventFromTwoThreadsAtOnce_writesOneRowEach() throws Exception {
        var event = UUID.randomUUID();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(4);
        try {
            var calls = new ArrayList<Future<Integer>>();
            for (var i = 0; i < 4; i++) {
                calls.add(pool.submit((Callable<Integer>) () -> {
                    start.await();
                    return notifyInTransaction(Set.of(ada, bob), NotificationType.REPLY_IN_WATCHED, "New reply", event);
                }));
            }
            start.countDown();
            var written = 0;
            for (var call : calls) {
                written += call.get();
            }

            assertThat(written).isEqualTo(2);
            assertThat(rowsOf(ada)).isEqualTo(1);
            assertThat(rowsOf(bob)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void table_linkThatIsNotASiteRelativePath_isRefusedByTheCheck() {
        var now = Timestamp.from(Instant.now());
        for (var link : List.of("https://evil.example", "//evil.example", "/\\evil.example")) {
            assertThatThrownBy(() -> jdbc.update(
                            "INSERT INTO notification.notifications (id, created_at, updated_at, created_by, updated_by,"
                                    + " user_id, type, title, link, source_event_id) VALUES (?, ?, ?, 'it', 'it', ?,"
                                    + " 'MENTION', 'x', ?, ?)",
                            UUID.randomUUID(),
                            now,
                            now,
                            ada,
                            link,
                            UUID.randomUUID()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notifications_link_chk");
        }
    }

    // GET list and unread count

    @Test
    void list_ownRows_newestFirstWithUnreadFilterAndPrivateNoStore() throws Exception {
        notifyInTransaction(Set.of(ada), NotificationType.MENTION, "older", UUID.randomUUID());
        jdbc.update(
                "UPDATE notification.notifications SET created_at = ? WHERE user_id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)),
                ada);
        notifyInTransaction(Set.of(ada), NotificationType.ANSWER_ACCEPTED, "newer", UUID.randomUUID());
        notifyInTransaction(Set.of(bob), NotificationType.MENTION, "bob's", UUID.randomUUID());
        jdbc.update(
                "UPDATE notification.notifications SET read_at = ? WHERE id = ?",
                Timestamp.from(Instant.now()),
                idOf(ada, "older"));

        mvc.perform(get(BASE).header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("newer"))
                .andExpect(jsonPath("$.items[0].type").value("ANSWER_ACCEPTED"))
                .andExpect(jsonPath("$.items[0].link").value(LINK))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].createdAt").exists())
                .andExpect(jsonPath("$.items[1].title").value("older"))
                .andExpect(jsonPath("$.items[1].read").value(true));
        mvc.perform(get(BASE).param("unreadOnly", "true").param("size", "1").header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].title").value("newer"));
        mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void list_sizeOrPageOutOfRange_isValidationFailed() throws Exception {
        for (var params :
                List.of(new String[] {"size", "101"}, new String[] {"size", "0"}, new String[] {"page", "-1"})) {
            mvc.perform(get(BASE).param(params[0], params[1]).header("Authorization", bearer(ada)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void endpoints_withoutToken_areUnauthenticated() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/unread-count")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/read")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/read-all")).andExpect(status().isUnauthorized());
    }

    @Test
    void list_staffTokenWithoutMfa_isAllowed() throws Exception {
        notifyInTransaction(Set.of(ada), NotificationType.MODERATION_QUEUE, "3 items wait", UUID.randomUUID());
        var staff = "Bearer " + tokens.of(ada, true, false, Role.MEMBER, Role.MODERATOR);

        mvc.perform(get(BASE + "/unread-count").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
        mvc.perform(get(BASE).header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].type").value("MODERATION_QUEUE"));
    }

    // POST mark one, mark all

    @Test
    void markRead_ownRow_isNoContentAndIdempotent() throws Exception {
        notifyInTransaction(Set.of(ada), NotificationType.MENTION, "x", UUID.randomUUID());
        var id = idOf(ada, "x");

        mvc.perform(post(BASE + "/" + id + "/read").header("Authorization", bearer(ada)))
                .andExpect(status().isNoContent());
        var firstRead =
                jdbc.queryForObject("SELECT read_at FROM notification.notifications WHERE id = ?", Timestamp.class, id);
        mvc.perform(post(BASE + "/" + id + "/read").header("Authorization", bearer(ada)))
                .andExpect(status().isNoContent());

        assertThat(firstRead).isNotNull();
        assertThat(jdbc.queryForObject(
                        "SELECT read_at FROM notification.notifications WHERE id = ?", Timestamp.class, id))
                .isEqualTo(firstRead);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_by FROM notification.notifications WHERE id = ?", String.class, id))
                .isEqualTo(ada.toString());
    }

    @Test
    void markRead_anotherMembersRow_isNotFoundAndStaysUnread() throws Exception {
        notifyInTransaction(Set.of(bob), NotificationType.MENTION, "bob's", UUID.randomUUID());
        var bobsRow = idOf(bob, "bob's");

        mvc.perform(post(BASE + "/" + bobsRow + "/read").header("Authorization", bearer(ada)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(jdbc.queryForObject(
                        "SELECT read_at FROM notification.notifications WHERE id = ?", Timestamp.class, bobsRow))
                .isNull();
        mvc.perform(get(BASE).header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void markRead_unknownId_isNotFound_malformedId_isBadRequest() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/read").header("Authorization", bearer(ada)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(post(BASE + "/not-a-uuid/read").header("Authorization", bearer(ada)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void markAll_marksOnlyTheCallersUnreadRows_secondCallMarksNone() throws Exception {
        notifyInTransaction(Set.of(ada, bob), NotificationType.MENTION, "a", UUID.randomUUID());
        notifyInTransaction(Set.of(ada), NotificationType.MENTION, "b", UUID.randomUUID());

        mvc.perform(post(BASE + "/read-all").header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.marked").value(2));
        mvc.perform(post(BASE + "/read-all").header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marked").value(0));

        mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(bob)))
                .andExpect(jsonPath("$.count").value(1));
    }

    // clean-up

    @Test
    void cleanup_deletesRowsOlderThan180DaysOnly_secondRunDeletesNothing() {
        notifyInTransaction(Set.of(ada), NotificationType.MENTION, "old", UUID.randomUUID());
        notifyInTransaction(Set.of(ada), NotificationType.MENTION, "young", UUID.randomUUID());
        jdbc.update(
                "UPDATE notification.notifications SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(181))),
                idOf(ada, "old"));
        jdbc.update(
                "UPDATE notification.notifications SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(179))),
                idOf(ada, "young"));

        assertThat(cleanup.cleanup()).isGreaterThanOrEqualTo(1);
        assertThat(cleanup.cleanup()).isZero();

        assertThat(jdbc.queryForList(
                        "SELECT title FROM notification.notifications WHERE user_id = ?", String.class, ada))
                .containsExactly("young");
    }
}
