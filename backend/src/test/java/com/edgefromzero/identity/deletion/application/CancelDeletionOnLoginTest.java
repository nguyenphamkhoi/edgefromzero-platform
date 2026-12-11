package com.edgefromzero.identity.deletion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.deletion.FakeDeletionStore;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CancelDeletionOnLoginTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final FakeDeletionStore store = new FakeDeletionStore();
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final CancelDeletionOnLogin cancel = new CancelDeletionOnLogin(store, audit);
    private final UUID id = UUID.randomUUID();

    @Test
    void cancelIfScheduled_verifiedAccountInGrace_isActiveAgainAndAudited() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW.plus(Duration.ofDays(2)));

        assertThat(cancel.cancelIfScheduled(id, NOW)).isTrue();

        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.ACTIVE);
        assertThat(store.rows.get(id).dueAt).isNull();
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.deletion-cancelled");
        assertThat(entry.getValue().actorId()).isEqualTo(id);
        assertThat(entry.getValue().targetId()).isEqualTo(id.toString());
    }

    @Test
    void cancelIfScheduled_unverifiedAccount_goesBackToPendingVerification() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW.plus(Duration.ofDays(2))).verified = false;

        cancel.cancelIfScheduled(id, NOW);

        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.PENDING_VERIFICATION);
    }

    @Test
    void cancelIfScheduled_liveAccount_changesNothingAndWritesNoAudit() {
        store.add(id, "ada", AccountStatus.ACTIVE, null);

        assertThat(cancel.cancelIfScheduled(id, NOW)).isFalse();

        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.ACTIVE);
        verifyNoInteractions(audit);
    }

    @Test
    void cancelIfScheduled_dueDateReached_isRefusedAndStaysScheduled() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW);

        assertThatThrownBy(() -> cancel.cancelIfScheduled(id, NOW))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS));

        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.DELETION_SCHEDULED);
        verifyNoInteractions(audit);
    }

    @Test
    void cancelIfScheduled_deletedAccount_isRefused() {
        store.add(id, null, AccountStatus.DELETED, null);

        assertThatThrownBy(() -> cancel.cancelIfScheduled(id, NOW))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS));
    }
}
