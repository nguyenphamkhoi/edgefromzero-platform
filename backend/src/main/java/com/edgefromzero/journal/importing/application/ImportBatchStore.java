package com.edgefromzero.journal.importing.application;

import com.edgefromzero.journal.importing.application.ImportViews.ImportBatchView;
import com.edgefromzero.journal.importing.domain.ImportBatch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Persistence of {@code journal.import_batches} and of the account's login hash ({@code
 * trading_accounts.login_number_hash}, decision 14). Every method reads or writes only the rows of {@code userId}.
 */
public interface ImportBatchStore {

    /**
     * The stored login hash of the owner's account (null when none), the row locked until the transaction ends, so two
     * imports into one account run one after the other.
     */
    @Nullable
    String lockLoginHash(UUID userId, UUID accountId);

    /** The stored login hash of the owner's account without a lock (the dry run); null when none. */
    @Nullable
    String loginHash(UUID userId, UUID accountId);

    /** Stores the hash when the account has none yet (the first real import with a login). */
    void storeLoginHash(UUID userId, UUID accountId, String hash);

    void insert(ImportBatch batch, String actor);

    /** The owner's batch; empty when it does not exist or is another member's. */
    Optional<ImportBatch> findOwned(UUID userId, UUID id);

    /** The owner's batch, locked until the transaction ends; empty when it does not exist or is another member's. */
    Optional<ImportBatch> findOwnedForUpdate(UUID userId, UUID id);

    /** Writes {@code undone_at}. */
    void markUndone(ImportBatch batch, String actor);

    /** The owner's batch with its account name. */
    Optional<ImportBatchView> viewOf(UUID userId, UUID id);

    /** The owner's batches (of one account when {@code accountId} is set), newest first. */
    List<ImportBatchView> page(UUID userId, @Nullable UUID accountId, int page, int size);

    long count(UUID userId, @Nullable UUID accountId);

    /** Every batch of the owner with its report, newest first, for the data export. */
    List<ImportBatch> allOf(UUID userId);

    /** Deletes every batch of the owner (the account deletion); the number deleted. */
    int deleteAllOf(UUID userId);
}
