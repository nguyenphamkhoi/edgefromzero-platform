package com.edgefromzero.identity.dataexport.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.dataexport.FakeExportStore;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RequestExportTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-10T10:00:00Z"));
    private final FakeExportStore store = new FakeExportStore();
    private final RequestExport exports = new RequestExport(store, clock);
    private final UUID user = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        store.liveAccounts.add(user);
    }

    @Test
    void request_firstTime_storesARequestedRow() {
        var requested = exports.request(user);

        assertThat(requested.status()).isEqualTo(ExportStatus.REQUESTED);
        assertThat(store.row(requested.id()).status()).isEqualTo(ExportStatus.REQUESTED);
        assertThat(store.row(requested.id()).requestedAt()).isEqualTo(clock.instant());
    }

    @Test
    void request_withinTwentyFourHours_isTooSoon() {
        exports.request(user);
        clock.advance(Duration.ofHours(23));

        assertThatThrownBy(() -> exports.request(user))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ExportErrorCode.EXPORT_TOO_SOON));
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void request_afterTwentyFourHours_isAccepted() {
        exports.request(user);
        clock.advance(Duration.ofHours(24));

        exports.request(user);

        assertThat(store.rows).hasSize(2);
    }

    @Test
    void request_afterAFailedExport_isAcceptedAtOnce() {
        var first = exports.request(user);
        store.markFailed(first.id(), clock.instant());

        exports.request(user);

        assertThat(store.rows).hasSize(2);
    }

    @Test
    void request_afterAReadyOrExpiredExport_stillCountsTheDay() {
        var first = exports.request(user);
        store.markReady(first.id(), "private/identity/exports/2026/a.zip", clock.instant(), clock.instant());
        store.expireNow(first.id(), clock.instant());
        clock.advance(Duration.ofHours(1));

        assertThatThrownBy(() -> exports.request(user)).isInstanceOf(BusinessException.class);
    }

    @Test
    void request_unknownAccount_isNotFound() {
        assertThatThrownBy(() -> exports.request(UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void mine_returnsOnlyTheAccountsOwnRowsNewestFirst() {
        var other = UUID.randomUUID();
        store.liveAccounts.add(other);
        exports.request(other);
        var first = exports.request(user);
        store.markFailed(first.id(), clock.instant());
        clock.advance(Duration.ofMinutes(5));
        var second = exports.request(user);

        var mine = exports.mine(user);

        assertThat(mine).extracting(e -> e.id()).containsExactly(second.id(), first.id());
    }
}
