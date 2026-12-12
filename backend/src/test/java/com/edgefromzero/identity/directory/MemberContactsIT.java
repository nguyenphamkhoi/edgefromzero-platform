package com.edgefromzero.identity.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * NTF-01 slice B against PostgreSQL (skipped without Docker): {@code MemberContacts.emailsOf} returns only active,
 * verified accounts without an active Ban, one exclusion per test.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class MemberContactsIT extends PostgresTestBase {

    @Autowired
    private MemberContacts contacts;

    @Autowired
    private JdbcTemplate jdbc;

    /** An account with this status; {@code verified} sets {@code email_verified_at}. Returns its id. */
    private UUID account(String status, boolean verified) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = "c" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level, deletion_due_at) VALUES (?, ?, ?, 'it',"
                        + " 'it', 0, ?, ?, 'Contact', ?, ?, 0, ?)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                status,
                verified ? now : null,
                "DELETION_SCHEDULED".equals(status)
                        ? Timestamp.from(Instant.now().plus(Duration.ofDays(7)))
                        : null);
        return id;
    }

    private String emailOf(UUID id) {
        return jdbc.queryForObject("SELECT email FROM identity.users WHERE id = ?", String.class, id);
    }

    private void ban(UUID user, Instant until, Instant liftedAt) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN',"
                        + " 'Seeded', ?, ?, ?, 'it')",
                UUID.randomUUID(),
                now,
                now,
                user,
                until == null ? null : Timestamp.from(until),
                liftedAt == null ? null : Timestamp.from(liftedAt),
                liftedAt == null ? null : "it");
    }

    @Test
    void emailsOf_activeVerifiedAccounts_returnsTheirAddresses() {
        var ada = account("ACTIVE", true);
        var bob = account("ACTIVE", true);

        var found = contacts.emailsOf(Set.of(ada, bob, UUID.randomUUID()));

        assertThat(found).containsOnlyKeys(ada, bob);
        assertThat(found.get(ada)).isEqualTo(emailOf(ada)).endsWith("@example.com");
    }

    @Test
    void emailsOf_unverifiedEmail_isAbsent() {
        var unverified = account("ACTIVE", false);

        assertThat(contacts.emailsOf(Set.of(unverified))).isEmpty();
    }

    @Test
    void emailsOf_pendingVerificationAccount_isAbsent() {
        var pending = account("PENDING_VERIFICATION", false);

        assertThat(contacts.emailsOf(Set.of(pending))).isEmpty();
    }

    @Test
    void emailsOf_deletionScheduledAccount_isAbsent() {
        var leaving = account("DELETION_SCHEDULED", true);

        assertThat(contacts.emailsOf(Set.of(leaving))).isEmpty();
    }

    @Test
    void emailsOf_deletedAccount_isAbsent() {
        var gone = account("ACTIVE", true);
        jdbc.update(
                "UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL, email_verified_at = NULL"
                        + " WHERE id = ?",
                gone);

        assertThat(contacts.emailsOf(Set.of(gone))).isEmpty();
    }

    @Test
    void emailsOf_activePermanentOrTimedBan_isAbsent() {
        var permanent = account("ACTIVE", true);
        var timed = account("ACTIVE", true);
        ban(permanent, null, null);
        ban(timed, Instant.now().plus(Duration.ofDays(2)), null);

        assertThat(contacts.emailsOf(Set.of(permanent, timed))).isEmpty();
    }

    @Test
    void emailsOf_liftedOrExpiredBan_isPresent() {
        var lifted = account("ACTIVE", true);
        var expired = account("ACTIVE", true);
        ban(lifted, null, Instant.now().minus(Duration.ofHours(1)));
        ban(expired, Instant.now().minus(Duration.ofHours(1)), null);

        assertThat(contacts.emailsOf(Set.of(lifted, expired))).containsOnlyKeys(lifted, expired);
    }

    @Test
    void emailsOf_emptySet_isEmpty_tooManyIds_isRefused() {
        assertThat(contacts.emailsOf(Set.of())).isEmpty();
        var tooMany = IntStream.range(0, MemberContacts.MAX_IDS + 1)
                .mapToObj(i -> UUID.randomUUID())
                .collect(Collectors.toCollection(HashSet::new));

        assertThatThrownBy(() -> contacts.emailsOf(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void verifiedMembers_pagesInIdOrder_withTheExclusionsOfEmailsOf() {
        var ada = account("ACTIVE", true);
        var bob = account("ACTIVE", true);
        var unverified = account("ACTIVE", false);
        var banned = account("ACTIVE", true);
        ban(banned, null, null);

        var seen = new java.util.ArrayList<MemberContacts.Contact>();
        UUID cursor = null;
        while (true) {
            var page = contacts.verifiedMembers(cursor, 100);
            if (page.isEmpty()) {
                break;
            }
            seen.addAll(page);
            cursor = page.get(page.size() - 1).id();
        }

        var ids = seen.stream().map(MemberContacts.Contact::id).toList();
        assertThat(ids).contains(ada, bob).doesNotContain(unverified, banned).doesNotHaveDuplicates();
        // PostgreSQL orders UUIDs as unsigned bytes, which is the order of their text form (UUID.compareTo is signed).
        assertThat(ids.stream().map(UUID::toString).toList()).isSorted();
        assertThat(seen.stream()
                        .filter(c -> c.id().equals(ada))
                        .findFirst()
                        .orElseThrow()
                        .email())
                .isEqualTo(emailOf(ada));
        assertThat(contacts.verifiedMembers(ada, 1))
                .singleElement()
                .satisfies(next -> assertThat(next.id().toString()).isGreaterThan(ada.toString()));
        assertThat(seen.get(0).toString()).doesNotContain("@");
    }

    @Test
    void verifiedMembers_limitOutOfRange_isRefused() {
        assertThatThrownBy(() -> contacts.verifiedMembers(null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> contacts.verifiedMembers(null, MemberContacts.MAX_IDS + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
