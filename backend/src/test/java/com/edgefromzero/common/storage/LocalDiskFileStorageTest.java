package com.edgefromzero.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class LocalDiskFileStorageTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path root;

    private LocalDiskFileStorage storage;

    @BeforeEach
    void setUp() {
        storage = new LocalDiskFileStorage(root);
    }

    @Test
    void put_thenOpenSizeExists_roundTripsTheBytes() throws IOException {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);
        var bytes = new byte[] {1, 2, 3, 4};

        storage.put(key, new ByteArrayInputStream(bytes), bytes.length);

        assertThat(storage.exists(key)).isTrue();
        assertThat(storage.size(key)).isEqualTo(4);
        try (var in = storage.open(key)) {
            assertThat(in.readAllBytes()).isEqualTo(bytes);
        }
        assertThat(root.resolve(key.value())).exists();
    }

    @Test
    void put_sameKeyTwice_replacesAndLeavesNoTempFile() throws IOException {
        var key = StorageKey.newKey(Area.PRIVATE, "journal", "png", CLOCK);

        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);
        storage.put(key, new ByteArrayInputStream(new byte[] {2, 3}), 2);

        assertThat(storage.size(key)).isEqualTo(2);
        try (var files = Files.list(root.resolve(key.value()).getParent())) {
            assertThat(files).hasSize(1);
        }
    }

    @Test
    void put_declaredSizeDiffers_failsAndLeavesNothing() throws IOException {
        var key = StorageKey.newKey(Area.PRIVATE, "journal", "png", CLOCK);

        assertThatThrownBy(() -> storage.put(key, new ByteArrayInputStream(new byte[] {1, 2}), 5))
                .isInstanceOf(UncheckedIOException.class);

        assertThat(storage.exists(key)).isFalse();
        try (var files = Files.list(root.resolve(key.value()).getParent())) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void open_missingFile_isNotFound() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);

        assertThatThrownBy(() -> storage.open(key))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> storage.size(key)).isInstanceOf(BusinessException.class);
        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void delete_existingAndMissing_neverFails() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);
        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);

        storage.delete(key);
        storage.delete(key);

        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void afterCommitDeletion_insideTransaction_deletesOnlyAfterCommit() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);
        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);

        TransactionSynchronizationManager.initSynchronization();
        try {
            AfterCommitDeletion.delete(storage, key);
            assertThat(storage.exists(key)).isTrue();
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(storage.exists(key)).isFalse();
    }

    @Test
    void afterCommitDeletion_rolledBack_keepsTheFile() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);
        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);

        TransactionSynchronizationManager.initSynchronization();
        try {
            AfterCommitDeletion.delete(storage, key);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(storage.exists(key)).isTrue();
    }

    @Test
    void afterCommitDeletion_noTransaction_deletesNow() {
        var key = StorageKey.newKey(Area.PUBLIC, "avatars", "png", CLOCK);
        storage.put(key, new ByteArrayInputStream(new byte[] {1}), 1);

        AfterCommitDeletion.delete(storage, key);

        assertThat(storage.exists(key)).isFalse();
    }
}
