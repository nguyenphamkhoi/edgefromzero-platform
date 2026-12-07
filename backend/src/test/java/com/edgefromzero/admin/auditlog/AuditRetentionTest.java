package com.edgefromzero.admin.auditlog;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.admin.auditlog.application.AuditRetention;
import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditRetentionTest {

    private static final Instant NOW = Instant.parse("2026-12-07T04:15:00Z");

    private static AuditRecord row(Instant at) {
        return new AuditRecord(
                UUID.randomUUID(), UUID.randomUUID(), at, null, "system", "a.b", "t", "1", null, null, null, "forum");
    }

    @Test
    void purge_rowsOlderThanRetention_areDeletedAndNewerKept() {
        var store = new FakeAuditLogStore();
        var old = row(NOW.minus(Duration.ofDays(731)));
        var edge = row(NOW.minus(Duration.ofDays(729)));
        store.insertIfAbsent(old);
        store.insertIfAbsent(edge);
        var retention = new AuditRetention(store, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofDays(730));

        var deleted = retention.purge();

        assertThat(deleted).isEqualTo(1);
        assertThat(store.rows).containsExactly(edge);
    }

    @Test
    void purge_moreRowsThanOneBatch_deletesAll() {
        var store = new FakeAuditLogStore();
        for (var i = 0; i < 2500; i++) {
            store.insertIfAbsent(row(NOW.minus(Duration.ofDays(800))));
        }
        var retention = new AuditRetention(store, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofDays(730));

        assertThat(retention.purge()).isEqualTo(2500);
        assertThat(store.rows).isEmpty();
    }
}
