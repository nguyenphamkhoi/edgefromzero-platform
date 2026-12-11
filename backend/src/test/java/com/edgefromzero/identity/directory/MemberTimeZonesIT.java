package com.edgefromzero.identity.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * JRN-13 slice B against PostgreSQL (skipped without Docker): {@code MemberTimeZones.of} answers the profile's zone, and
 * UTC for a profile without a zone, an unreadable zone, an unknown and a deleted account.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class MemberTimeZonesIT extends PostgresTestBase {

    @Autowired
    private MemberTimeZones zones;

    @Autowired
    private JdbcTemplate jdbc;

    /** An account with this status and profile zone; returns its id. */
    private UUID account(String status, String timeZone) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var live = !"DELETED".equals(status);
        var handle = "z" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, time_zone, trust_level) VALUES (?, ?, ?, 'it', 'it',"
                        + " 0, ?, ?, 'Zone', ?, ?, ?, 0)",
                id,
                now,
                now,
                live ? handle + "@example.com" : null,
                live ? handle : null,
                status,
                now,
                timeZone);
        return id;
    }

    @Test
    void of_membersOfEveryKind_answersTheProfileZoneOrUtc() {
        var hanoi = account("ACTIVE", "Asia/Ho_Chi_Minh");
        var scheduled = account("DELETION_SCHEDULED", "Europe/Berlin");
        var none = account("ACTIVE", null);
        var unreadable = account("ACTIVE", "Mars/Olympus");
        var deleted = account("DELETED", "Asia/Tokyo");
        var unknown = UUID.randomUUID();

        var result = zones.of(Set.of(hanoi, scheduled, none, unreadable, deleted, unknown));

        assertThat(result)
                .containsEntry(hanoi, ZoneId.of("Asia/Ho_Chi_Minh"))
                .containsEntry(scheduled, ZoneId.of("Europe/Berlin"))
                .containsEntry(none, ZoneOffset.UTC)
                .containsEntry(unreadable, ZoneOffset.UTC)
                .containsEntry(deleted, ZoneOffset.UTC)
                .containsEntry(unknown, ZoneOffset.UTC)
                .hasSize(6);
    }

    @Test
    void of_noIds_answersAnEmptyMap() {
        assertThat(zones.of(Set.of())).isEmpty();
    }

    @Test
    void of_moreThan500Ids_isAProgrammingError() {
        var ids = IntStream.range(0, MemberTimeZones.MAX_IDS + 1)
                .mapToObj(i -> UUID.randomUUID())
                .collect(Collectors.toSet());

        assertThatThrownBy(() -> zones.of(ids)).isInstanceOf(IllegalArgumentException.class);
    }
}
