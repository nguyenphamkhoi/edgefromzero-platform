package com.edgefromzero.identity.dataexport.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.storage.LocalDiskFileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.dataexport.FakeExportStore;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloadExportTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String KEY = "private/identity/exports/2026/0198a000-0000-7000-8000-0000000000aa.zip";

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeExportStore store = new FakeExportStore();
    private final UUID user = UUID.randomUUID();
    private final UUID exportId = UUID.randomUUID();
    private LocalDiskFileStorage storage;
    private DownloadExport download;

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskFileStorage(dir);
        download = new DownloadExport(store, storage, clock);
        store.insertRequested(exportId, user, NOW.minusSeconds(120));
        store.markReady(exportId, KEY, NOW.minusSeconds(60), NOW.plusSeconds(3600));
        storage.put(new StorageKey(KEY), new ByteArrayInputStream("zip".getBytes(StandardCharsets.UTF_8)), 3);
        store.grants.put(OneTimeToken.hash("raw"), new ExportStore.Grant(user, exportId));
    }

    private static void assertInvalid(Throwable e) {
        assertThat(e)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        b -> assertThat(b.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    @Test
    void open_validToken_returnsTheFileAndExpiresTheExport() throws IOException {
        try (var file = download.open("raw").content()) {
            assertThat(file.readAllBytes()).isEqualTo("zip".getBytes(StandardCharsets.UTF_8));
        }

        assertThat(store.row(exportId).status()).isEqualTo(ExportStatus.EXPIRED);
        assertThat(store.row(exportId).expiresAt()).isEqualTo(NOW);
    }

    @Test
    void open_streamClosedBeforeTheEnd_marksTheExportFailedSoTheMemberCanAskAgain() throws IOException {
        var content = download.open("raw").content();
        content.read(); // one byte of three, then the connection drops
        content.close();
        content.close();

        assertThat(store.row(exportId).status()).isEqualTo(ExportStatus.FAILED);
        assertThat(store.lastCountedRequestAt(user)).isEmpty();
    }

    @Test
    void open_streamReadToTheEnd_staysExpired() throws IOException {
        try (var content = download.open("raw").content()) {
            content.transferTo(java.io.OutputStream.nullOutputStream());
        }

        assertThat(store.row(exportId).status()).isEqualTo(ExportStatus.EXPIRED);
    }

    @Test
    void open_returnsSizeAndTheReadyDate() throws IOException {
        var file = download.open("raw");
        file.content().close();

        assertThat(file.size()).isEqualTo(3);
        assertThat(file.date()).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void open_secondTime_isInvalid() throws IOException {
        download.open("raw").content().close();

        assertThatThrownBy(() -> download.open("raw")).satisfies(DownloadExportTest::assertInvalid);
    }

    @Test
    void open_unknownToken_isInvalid() {
        assertThatThrownBy(() -> download.open("other")).satisfies(DownloadExportTest::assertInvalid);
    }

    @Test
    void open_exportOfAnotherAccount_isInvalid() {
        store.grants.put(OneTimeToken.hash("theirs"), new ExportStore.Grant(UUID.randomUUID(), exportId));

        assertThatThrownBy(() -> download.open("theirs")).satisfies(DownloadExportTest::assertInvalid);
    }

    @Test
    void open_expiredExport_isInvalid() {
        clock.advance(java.time.Duration.ofHours(2));

        assertThatThrownBy(() -> download.open("raw")).satisfies(DownloadExportTest::assertInvalid);
    }

    @Test
    void open_fileMissing_isInvalid() {
        storage.delete(new StorageKey(KEY));

        assertThatThrownBy(() -> download.open("raw")).satisfies(DownloadExportTest::assertInvalid);
    }
}
