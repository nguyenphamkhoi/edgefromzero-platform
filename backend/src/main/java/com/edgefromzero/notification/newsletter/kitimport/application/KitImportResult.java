package com.edgefromzero.notification.newsletter.kitimport.application;

import java.util.List;

/**
 * What a Kit import did, or would do on a dry run (MIG-04). Every data row is counted once: {@code rows} =
 * {@code confirmedCreated + unsubscribedCreated + pendingUpgraded + existingUnchanged + skippedUnconfirmed +
 * duplicatesMerged + refusedCount}. {@code refused} lists at most 200 rows by line and reason, never an address.
 */
public record KitImportResult(
        boolean dryRun,
        int rows,
        int confirmedCreated,
        int unsubscribedCreated,
        int pendingUpgraded,
        int existingUnchanged,
        int skippedUnconfirmed,
        int duplicatesMerged,
        int refusedCount,
        List<KitImportRefusedRow> refused) {

    public KitImportResult {
        refused = List.copyOf(refused);
    }

    /** A refused row: its line in the file (1 = the header line) and why. */
    public record KitImportRefusedRow(int line, String reason) {}
}
