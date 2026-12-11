package com.edgefromzero.identity.deletion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.deletion.FakeDeletionStore;
import com.edgefromzero.identity.role.application.RoleStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.io.ByteArrayInputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class ExecuteDeletionTest {

    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final String AVATAR = "public/identity/avatars/2026/0192a000-0000-7000-8000-000000000001.png";
    private static final String ZIP = "private/identity/exports/2026/0192a000-0000-7000-8000-000000000002.zip";

    /** No database here: a transaction manager that does nothing, so the template just runs the callback. */
    private static final class NoTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeDeletionStore store = new FakeDeletionStore();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final RoleStore roles = mock(RoleStore.class);
    // Fixed: a random id can contain the handle "ada" and trip the no-personal-data assertion.
    private final UUID id = UUID.fromString("0192a000-0000-7000-8000-0000000000e1");
    private FileStorage storage;
    private ExecuteDeletion execute;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskFileStorage(dir);
        execute = new ExecuteDeletion(store, roles, outbox, audit, storage, clock, new NoTransactions());
    }

    private void put(String key) {
        storage.put(new StorageKey(key), new ByteArrayInputStream(new byte[] {1, 2, 3}), 3);
    }

    @Test
    void deleteNext_nothingDue_returnsFalseAndTouchesNothing() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW.plusSeconds(1));
        store.add(UUID.randomUUID(), "bob", AccountStatus.ACTIVE, null);

        assertThat(execute.deleteNext()).isFalse();

        verifyNoInteractions(outbox, audit);
        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.DELETION_SCHEDULED);
    }

    @Test
    void deleteNext_dueAccount_isAnonymisedItsRowsAndFilesGoAndEventAndAuditAreWritten() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW).avatarKey = AVATAR;
        store.exportFiles.put(id, List.of(ZIP));
        put(AVATAR);
        put(ZIP);

        assertThat(execute.deleteNext()).isTrue();

        var row = store.rows.get(id);
        assertThat(row.anonymised).isTrue();
        assertThat(row.rowsDeleted).isTrue();
        assertThat(row.status).isEqualTo(AccountStatus.DELETED);
        assertThat(row.email).isNull();
        assertThat(row.displayName).isEqualTo("Deleted member");
        assertThat(storage.exists(new StorageKey(AVATAR))).isFalse();
        assertThat(storage.exists(new StorageKey(ZIP))).isFalse();
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.deleted"), eq(1), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new DeletionEvents.Deleted(id));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.deleted");
        assertThat(entry.getValue().actorId()).isNull();
        assertThat(entry.getValue().actorLabel()).isEqualTo("system");
        assertThat(entry.getValue().targetId()).isEqualTo(id.toString());
        assertThat(entry.getValue().toString()).doesNotContain("ada");
    }

    @Test
    void deleteNext_dueAccount_locksTheAdministratorRowsBeforeTheAccountRow() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW);

        execute.deleteNext();

        verify(roles).lockAdministratorRows();
    }

    @Test
    void deleteNext_secondCallAfterTheOnlyDueAccount_returnsFalse() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW);
        execute.deleteNext();

        assertThat(execute.deleteNext()).isFalse();
    }

    @Test
    void deleteNext_fileDeleteFails_isLoggedAndTheDeletionStillCounts() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW).avatarKey = AVATAR;
        var failing = mock(FileStorage.class);
        org.mockito.Mockito.doThrow(new UncheckedIOException(new java.io.IOException("disk")))
                .when(failing)
                .delete(new StorageKey(AVATAR));
        execute = new ExecuteDeletion(store, roles, outbox, audit, failing, clock, new NoTransactions());

        assertThat(execute.deleteNext()).isTrue();

        assertThat(store.rows.get(id).status).isEqualTo(AccountStatus.DELETED);
    }

    @Test
    void deleteNext_clockBeforeTheDueDate_leavesTheAccount() {
        store.add(id, "ada", AccountStatus.DELETION_SCHEDULED, NOW.plus(Duration.ofHours(1)));

        assertThat(execute.deleteNext()).isFalse();
    }
}
