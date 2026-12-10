package com.edgefromzero.identity.dataexport.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.dataexport.FakeExportStore;
import com.edgefromzero.identity.dataexport.application.DataExportEvents.ExportReady;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class BuildExportTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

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

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeExportStore store = new FakeExportStore();
    private final FakeOneTimeTokens tokens = new FakeOneTimeTokens();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final UUID user = UUID.randomUUID();
    private final UUID exportId = UUID.randomUUID();
    private LocalDiskFileStorage storage;
    private Path root;
    private boolean failing;

    @TempDir
    Path dir;

    private BuildExport builder() {
        root = dir.resolve("root");
        storage = new LocalDiskFileStorage(root);
        PersonalDataExporter exporter = new PersonalDataExporter() {
            @Override
            public String section() {
                return "identity";
            }

            @Override
            public ExportPart export(UUID userId) {
                if (failing) {
                    throw new IllegalStateException("boom");
                }
                return ExportPart.empty();
            }
        };
        return new BuildExport(
                store,
                tokens,
                outbox,
                audit,
                storage,
                List.of(exporter),
                new ObjectMapper().findAndRegisterModules(),
                clock,
                new NoTransactions(),
                "https://beta.example.test/");
    }

    @BeforeEach
    void setUp() {
        store.liveAccounts.add(user);
        store.recipients.put(user, new ExportStore.Recipient("ada@example.test", "Ada", "ada"));
        store.insertRequested(exportId, user, NOW);
    }

    private long filesUnder(Path path) throws IOException {
        if (!Files.exists(path)) {
            return 0;
        }
        try (var stream = Files.walk(path)) {
            return stream.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void buildNext_noRequest_returnsFalse() {
        var builder = builder();
        store.rows.clear();

        assertThat(builder.buildNext()).isFalse();
    }

    @Test
    void buildNext_requestedExport_becomesReadyWithFileTokenEventAndAudit() throws IOException {
        var builder = builder();

        assertThat(builder.buildNext()).isTrue();

        var row = store.row(exportId);
        assertThat(row.status()).isEqualTo(ExportStatus.READY);
        assertThat(row.expiresAt()).isEqualTo(NOW.plusSeconds(24 * 3600));
        assertThat(row.fileKey()).startsWith("private/identity/exports/2026/").endsWith(".zip");
        assertThat(storage.exists(new StorageKey(row.fileKey()))).isTrue();
        assertThat(tokens.tokens).singleElement().satisfies(t -> {
            assertThat(t.purpose()).isEqualTo(TokenPurpose.EXPORT_DOWNLOAD);
            assertThat(t.userId()).isEqualTo(user);
            assertThat(t.dataJson()).contains(exportId.toString());
            assertThat(t.expiresAt()).isEqualTo(NOW.plusSeconds(24 * 3600));
        });
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publishSensitive(eq("identity"), eq("identity.export.ready"), eq(1), event.capture());
        var ready = (ExportReady) event.getValue();
        assertThat(ready.email()).isEqualTo("ada@example.test");
        assertThat(ready.link()).startsWith("https://beta.example.test/account/export#token=");
        assertThat(ready.expiresAt()).isEqualTo(NOW.plusSeconds(24 * 3600));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.data-exported");
        assertThat(entry.getValue().actorId()).isEqualTo(user);
        assertThat(entry.getValue().after()).containsEntry("exportId", exportId.toString());
    }

    @Test
    void buildNext_anExporterFails_marksFailedAndLeavesNoFileOrEvent() throws IOException {
        var builder = builder();
        failing = true;

        assertThat(builder.buildNext()).isTrue();

        assertThat(store.row(exportId).status()).isEqualTo(ExportStatus.FAILED);
        assertThat(filesUnder(root)).isZero();
        verify(outbox, never()).publishSensitive(any(), any(), eq(1), any());
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void buildNext_accountWithoutAddress_marksFailedAndDeletesTheFile() throws IOException {
        var builder = builder();
        store.recipients.put(user, new ExportStore.Recipient(null, "Deleted member", null));

        builder.buildNext();

        assertThat(store.row(exportId).status()).isEqualTo(ExportStatus.FAILED);
        assertThat(filesUnder(root)).isZero();
    }

    @Test
    void buildNext_afterAFailure_theMemberCanAskAgain() {
        var builder = builder();
        failing = true;
        builder.buildNext();
        failing = false;

        var again = new RequestExport(store, clock).request(user);

        assertThat(store.row(again.id()).status()).isEqualTo(ExportStatus.REQUESTED);
    }
}
