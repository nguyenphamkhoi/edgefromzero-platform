package com.edgefromzero.identity.sanction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** ADM-04 slice B without Spring or a database: parameter checks, the trimmed query, offset, now from the clock. */
class ListActiveMutesTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private record Call(String q, Instant now, long offset, int limit) {}

    private final List<Call> calls = new ArrayList<>();
    private final ActiveMute row =
            new ActiveMute(UUID.randomUUID(), "bob", "Bob", "Spam", NOW.plusSeconds(60), "mod", NOW.minusSeconds(60));

    private final ActiveMuteStore store = new ActiveMuteStore() {
        @Override
        public List<ActiveMute> activeMutes(String q, Instant now, long offset, int limit) {
            calls.add(new Call(q, now, offset, limit));
            return List.of(row);
        }

        @Override
        public long countActiveMutes(String q, Instant now) {
            return 7;
        }
    };

    private final ListActiveMutes service = new ListActiveMutes(store, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void list_validPage_passesOffsetTrimmedQueryAndClockTime() {
        var page = service.list("  Bo  ", 2, 3);

        assertThat(page).isEqualTo(new ActiveMutePage(List.of(row), 2, 3, 7));
        assertThat(calls).containsExactly(new Call("Bo", NOW, 6, 3));
    }

    @Test
    void list_blankQuery_listsWithoutFilter() {
        service.list("   ", 0, 100);

        assertThat(calls).containsExactly(new Call(null, NOW, 0, 100));
    }

    @Test
    void list_outOfRangeValues_throwValidationFailed() {
        for (var bad : List.<Runnable>of(
                () -> service.list(null, -1, 25),
                () -> service.list(null, 0, 0),
                () -> service.list(null, 0, 101),
                () -> service.list("x".repeat(101), 0, 25))) {
            assertThatThrownBy(bad::run)
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
        assertThat(calls).isEmpty();
    }
}
