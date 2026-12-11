package com.edgefromzero.identity.deletion.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.role.application.RoleStore;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * IDN-13: executes the deletion of one account whose grace period is over (job {@code identity.deletions}). Not
 * transactional itself: one short transaction takes the account ({@code FOR UPDATE SKIP LOCKED}, the status checked under
 * the lock; an account under an active ban waits for the end of the ban), anonymises its row (plan decision 24), deletes the other identity rows and writes {@code identity.user.deleted}
 * and the audit entry; the files (avatar, export ZIPs) are deleted after the commit, so a rolled-back run loses nothing.
 */
@Service
public class ExecuteDeletion {

    private static final Logger log = LoggerFactory.getLogger(ExecuteDeletion.class);

    /** Row work done inside the transaction; the keys are the files to delete once it committed. */
    private record Done(List<String> fileKeys) {}

    private final DeletionStore store;
    private final RoleStore roles;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final FileStorage storage;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public ExecuteDeletion(
            DeletionStore store,
            RoleStore roles,
            OutboxPublisher outbox,
            AuditRecorder audit,
            FileStorage storage,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.store = store;
        this.roles = roles;
        this.outbox = outbox;
        this.audit = audit;
        this.storage = storage;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Deletes the oldest due account; false when none is due (or every due one is held by another worker). */
    public boolean deleteNext() {
        var done = transactions.execute(status -> {
            var now = clock.instant();
            // The administrator rows are locked before the account row, the order of a role change (IDN-10) and of
            // RequestDeletion, so the job and a role change on the same Administrator cannot deadlock.
            roles.lockAdministratorRows();
            var due = store.claimNextDue(now).orElse(null);
            if (due == null) {
                return null;
            }
            var keys = new ArrayList<String>();
            if (due.avatarKey() != null) {
                keys.add(due.avatarKey());
            }
            keys.addAll(store.deleteAccountRows(due.id(), due.email()));
            store.anonymise(due.id(), now);
            outbox.publish(
                    IdentityModuleConfig.SCHEMA, DeletionEvents.DELETED, 1, new DeletionEvents.Deleted(due.id()));
            audit.record(
                    IdentityModuleConfig.SCHEMA,
                    new AuditEntry(
                            null,
                            "system",
                            DeletionEvents.DELETED_AUDIT_ACTION,
                            "user",
                            due.id().toString(),
                            null,
                            null,
                            Map.of("status", "DELETED"),
                            now));
            return new Done(keys);
        });
        if (done == null) {
            return false;
        }
        deleteFiles(done.fileKeys());
        return true;
    }

    private void deleteFiles(List<String> keys) {
        for (var key : keys) {
            try {
                storage.delete(StorageKey.parse(key, DeletionEvents.KEY_PREFIX));
            } catch (RuntimeException e) {
                // The rows are gone; an orphaned file costs space only and is named here for the operator.
                log.warn("Could not delete the file {} of a deleted account", key, e);
            }
        }
    }
}
