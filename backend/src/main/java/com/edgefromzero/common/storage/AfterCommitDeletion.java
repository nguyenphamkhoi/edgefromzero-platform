package com.edgefromzero.common.storage;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Removes a replaced or deleted file only after the business change committed (ADR 0010 point 5). */
public final class AfterCommitDeletion {

    private AfterCommitDeletion() {}

    /** Inside a transaction the delete waits for the commit (and never happens on rollback); outside it runs now. */
    public static void delete(FileStorage storage, StorageKey key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.delete(key);
                }
            });
        } else {
            storage.delete(key);
        }
    }
}
