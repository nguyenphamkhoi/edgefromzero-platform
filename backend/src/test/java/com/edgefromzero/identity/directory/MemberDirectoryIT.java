package com.edgefromzero.identity.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.facade.MemberDirectory;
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
 * CMS-01 slice B and FRM-12 slice B against PostgreSQL (skipped without Docker): {@code MemberDirectory.find} and
 * {@code staffWith}.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class MemberDirectoryIT extends PostgresTestBase {

    @Autowired
    private MemberDirectory directory;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID account(String prefix, String avatarKey, int trustLevel, String... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level, avatar_key) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?,"
                        + " 'ACTIVE', ?, ?)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                trustLevel,
                avatarKey);
        for (var role : roles) {
            jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)", id, role, now);
        }
        return id;
    }

    private void sanction(UUID user, String kind, Instant until, Instant liftedAt) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, ?, 'Seeded',"
                        + " ?, ?, ?, 'it')",
                UUID.randomUUID(),
                now,
                now,
                user,
                kind,
                until == null ? null : Timestamp.from(until),
                liftedAt == null ? null : Timestamp.from(liftedAt),
                liftedAt == null ? null : "it");
    }

    @Test
    void find_liveMembers_returnsHandleNameAvatarTrustLevelRolesAndActiveMute() {
        var muteEnd = Instant.now().plus(Duration.ofDays(3));
        var ada = account("ada", "public/identity/avatars/2026/0192abcd-ef01.png", 2, "MEMBER", "AUTHOR");
        var bob = account("bob", null, 0, "MEMBER");
        sanction(ada, "MUTE", muteEnd, null);
        sanction(bob, "MUTE", Instant.now().plus(Duration.ofDays(1)), Instant.now()); // lifted
        sanction(bob, "BAN", null, null); // banned members are still shown

        var found = directory.find(Set.of(ada, bob, UUID.randomUUID()));

        assertThat(found).containsOnlyKeys(ada, bob);
        var a = found.get(ada);
        assertThat(a.handle()).startsWith("ada");
        assertThat(a.displayName()).isEqualTo("Name ada");
        assertThat(a.avatarUrl()).isEqualTo("/media/identity/avatars/2026/0192abcd-ef01.png");
        assertThat(a.trustLevel()).isEqualTo(2);
        assertThat(a.roles()).containsExactlyInAnyOrder("MEMBER", "AUTHOR");
        assertThat(a.muted()).isTrue();
        assertThat(a.mutedUntil()).isCloseTo(muteEnd, org.assertj.core.api.Assertions.within(Duration.ofMillis(1)));
        var b = found.get(bob);
        assertThat(b.avatarUrl()).isNull();
        assertThat(b.muted()).isFalse();
        assertThat(b.roles()).containsExactly("MEMBER");
    }

    @Test
    void find_expiredMute_isNotActive() {
        var cat = account("cat", null, 1, "MEMBER");
        sanction(cat, "MUTE", Instant.now().minus(Duration.ofHours(1)), null);

        assertThat(directory.find(Set.of(cat)).get(cat).mutedUntil()).isNull();
    }

    @Test
    void find_deletedAccount_isAbsent() {
        var gone = account("gone", null, 0, "MEMBER");
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", gone);

        assertThat(directory.find(Set.of(gone))).isEmpty();
    }

    @Test
    void staffWith_liveUnbannedHolders_ofThatRoleOnly() {
        var mod = account("smod", null, 0, "MEMBER", "MODERATOR");
        var admin = account("sadm", null, 0, "MEMBER", "ADMIN");
        var member = account("smem", null, 0, "MEMBER");
        var banned = account("sban", null, 0, "MEMBER", "MODERATOR");
        sanction(banned, "BAN", null, null);
        var banEnded = account("send", null, 0, "MEMBER", "MODERATOR");
        sanction(banEnded, "BAN", Instant.now().minus(Duration.ofHours(1)), null);
        var unbanned = account("slif", null, 0, "MEMBER", "MODERATOR");
        sanction(unbanned, "BAN", null, Instant.now());
        var muted = account("smut", null, 0, "MEMBER", "MODERATOR");
        sanction(muted, "MUTE", Instant.now().plus(Duration.ofDays(1)), null);
        var gone = account("sgon", null, 0, "MEMBER", "MODERATOR");
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", gone);

        var moderators = directory.staffWith("MODERATOR");
        var admins = directory.staffWith("ADMIN");

        assertThat(moderators).contains(mod, banEnded, unbanned, muted).doesNotContain(admin, member, banned, gone);
        assertThat(admins).contains(admin).doesNotContain(mod, member);
        assertThatThrownBy(() -> directory.staffWith("OWNER")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void find_emptySet_isEmpty_tooManyIds_isRefused() {
        assertThat(directory.find(Set.of())).isEmpty();
        var tooMany = IntStream.range(0, MemberDirectory.MAX_IDS + 1)
                .mapToObj(i -> UUID.randomUUID())
                .collect(Collectors.toCollection(HashSet::new));

        assertThatThrownBy(() -> directory.find(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- findByHandles (FRM-05)

    private String handleOf(UUID id) {
        return jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, id);
    }

    @Test
    void findByHandles_liveMembersBannedAndMutedIncluded_byLowerCaseHandle() {
        var ada = account("ada", null, 1, "MEMBER");
        var bob = account("bob", null, 0, "MEMBER");
        var gone = account("gone", null, 0, "MEMBER");
        var goneHandle = handleOf(gone);
        sanction(ada, "MUTE", Instant.now().plus(Duration.ofDays(1)), null);
        sanction(bob, "BAN", null, null);
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", gone);

        var found = directory.findByHandles(
                Set.of(handleOf(ada).toUpperCase(java.util.Locale.ROOT), handleOf(bob), goneHandle, "nobody_xyz"));

        assertThat(found).containsOnlyKeys(handleOf(ada), handleOf(bob));
        assertThat(found.get(handleOf(ada)).id()).isEqualTo(ada);
        assertThat(found.get(handleOf(ada)).muted()).isTrue();
        assertThat(found.get(handleOf(bob)).displayName()).isEqualTo("Name bob");
    }

    @Test
    void findByHandles_emptySet_isEmpty_tooManyHandles_isRefused() {
        assertThat(directory.findByHandles(Set.of())).isEmpty();
        var tooMany = IntStream.range(0, MemberDirectory.MAX_IDS + 1)
                .mapToObj(i -> "h" + i)
                .collect(Collectors.toCollection(HashSet::new));

        assertThatThrownBy(() -> directory.findByHandles(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }
}
