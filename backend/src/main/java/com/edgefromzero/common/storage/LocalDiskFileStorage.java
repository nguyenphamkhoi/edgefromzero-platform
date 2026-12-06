package com.edgefromzero.common.storage;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** {@link FileStorage} on the local disk, rooted at {@code FILE_STORAGE_ROOT}. Writes go to a temp file, then an atomic move. */
public class LocalDiskFileStorage implements FileStorage {

    private final Path root;

    public LocalDiskFileStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public void put(StorageKey key, InputStream content, long size) {
        var target = resolve(key);
        Path temp = null;
        try {
            Files.createDirectories(target.getParent());
            temp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
            var copied = Files.copy(content, temp, StandardCopyOption.REPLACE_EXISTING);
            if (copied != size) {
                throw new IOException("Expected " + size + " bytes but read " + copied);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store " + key.value(), e);
        } finally {
            deleteQuietly(temp);
        }
    }

    @Override
    public InputStream open(StorageKey key) {
        try {
            return Files.newInputStream(resolve(key));
        } catch (NoSuchFileException e) {
            throw notFound();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not open " + key.value(), e);
        }
    }

    @Override
    public long size(StorageKey key) {
        try {
            return Files.size(resolve(key));
        } catch (NoSuchFileException e) {
            throw notFound();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the size of " + key.value(), e);
        }
    }

    @Override
    public boolean exists(StorageKey key) {
        return Files.isRegularFile(resolve(key));
    }

    @Override
    public void delete(StorageKey key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete " + key.value(), e);
        }
    }

    /** The key pattern already forbids traversal; this check keeps the root as a second, independent guard. */
    private Path resolve(StorageKey key) {
        var path = root.resolve(key.value()).normalize();
        if (!path.startsWith(root) || path.equals(root)) {
            throw new BusinessException(StorageErrorCode.STORAGE_KEY_INVALID, "The storage key is not valid.");
        }
        return path;
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "The file was not found.");
    }

    private static void deleteQuietly(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // a leftover temp file is only disk space; the original error is the one to report
            }
        }
    }
}
