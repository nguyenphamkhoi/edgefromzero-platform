package com.edgefromzero.identity.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The IDN-01 tables and the attempt counter against PostgreSQL (skipped without Docker). */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class AttemptCountersIT extends PostgresTestBase {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Instant T0 = Instant.parse("2026-12-07T10:00:00Z");

    @Autowired
    private AttemptCounters counters;

    @Autowired
    private AttemptCounterReset reset;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void release_takesOneOffAndNeverGoesBelowZero() {
        var key = "login:ip:" + UUID.randomUUID();
        counters.hit(key, HOUR, T0);
        counters.hit(key, HOUR, T0);

        reset.release(key);
        assertThat(counters.hit(key, HOUR, T0).count()).isEqualTo(2);
        reset.release(key);
        reset.release(key);
        reset.release(key);

        assertThat(counters.hit(key, HOUR, T0).count()).isEqualTo(1);
    }

    @Test
    void clear_deletesTheCounterSoTheNextHitIsTheFirst() {
        var key = "login:acct:" + UUID.randomUUID();
        counters.hit(key, HOUR, T0);
        counters.hit(key, HOUR, T0);

        reset.clear(key);

        assertThat(counters.hit(key, HOUR, T0).count()).isEqualTo(1);
    }

    @Test
    void hit_insideTheWindow_countsUpAndKeepsTheWindowStart() {
        var key = "register:ip:" + UUID.randomUUID();

        assertThat(counters.hit(key, HOUR, T0).count()).isEqualTo(1);
        var second = counters.hit(key, HOUR, T0.plusSeconds(60));

        assertThat(second.count()).isEqualTo(2);
        assertThat(second.windowStart()).isEqualTo(T0);
    }

    @Test
    void hit_afterTheWindow_startsANewWindowAtOne() {
        var key = "register:ip:" + UUID.randomUUID();
        counters.hit(key, HOUR, T0);
        counters.hit(key, HOUR, T0.plusSeconds(10));

        var later = counters.hit(key, HOUR, T0.plus(HOUR).plusSeconds(1));

        assertThat(later.count()).isEqualTo(1);
        assertThat(later.windowStart()).isEqualTo(T0.plus(HOUR).plusSeconds(1));
    }

    @Test
    void hit_fromManyThreads_losesNoCount() throws Exception {
        var key = "register:ip:" + UUID.randomUUID();
        var threads = 16;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var results = new ArrayList<Future<Integer>>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> counters.hit(key, HOUR, T0).count()));
            }
            var seen = new ArrayList<Integer>();
            for (var result : results) {
                seen.add(result.get());
            }
            assertThat(seen)
                    .containsExactlyInAnyOrder(java.util.stream.IntStream.rangeClosed(1, threads)
                            .boxed()
                            .toArray(Integer[]::new));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void users_withTheSameEmailOnTwoLiveAccounts_violatesTheLiveUniqueIndex() {
        insertUser("same@example.com", "first_one", "PENDING_VERIFICATION");

        assertThatThrownBy(() -> insertUser("same@example.com", "second_one", "ACTIVE"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_email_live_uq");
    }

    @Test
    void users_withTheSameHandleOnTwoLiveAccounts_violatesTheLiveUniqueIndex() {
        insertUser("a1@example.com", "shared_handle", "ACTIVE");

        assertThatThrownBy(() -> insertUser("a2@example.com", "shared_handle", "ACTIVE"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_handle_live_uq");
    }

    @Test
    void users_deletedAccountWithNullEmailAndHandle_isAllowedAndFreesTheValues() {
        insertUser("freed@example.com", "freed_handle", "ACTIVE");
        jdbc.update(
                "UPDATE identity.users SET email = NULL, handle = NULL, status = 'DELETED' WHERE handle = 'freed_handle'");

        insertUser("freed@example.com", "freed_handle", "PENDING_VERIFICATION");
    }

    @Test
    void users_liveAccountWithoutEmail_violatesTheLiveCheck() {
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, display_name,"
                                + " status, trust_level) VALUES (?, now(), now(), 'system', 'system', 'X', 'ACTIVE', 0)",
                        UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_live_chk");
    }

    @Test
    void users_withStatusBanned_violatesTheStatusCheck() {
        assertThatThrownBy(() -> insertUser("ban@example.com", "banned_one", "BANNED"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("users_status_chk");
    }

    private void insertUser(String email, String handle, String status) {
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, now(), now(), 'system', 'system', ?, ?, 'X', ?, 0)",
                UUID.randomUUID(),
                email,
                handle,
                status);
    }
}
