package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.identity.dataexport.domain.DataExport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code identity.data_exports} and of the download token's data. */
public interface ExportStore {

    /** The account the ZIP is for and the address the link goes to. The address is personal data. */
    record Recipient(String email, String displayName, String handle) {

        @Override
        public String toString() {
            return "Recipient[***]";
        }
    }

    /** A row the job took: only the ids it needs. */
    record Claimed(UUID id, UUID userId) {}

    /** What a consumed download token names. */
    record Grant(UUID userId, UUID exportId) {}

    /** Locks the live account's row until the end of the transaction; false when there is none. */
    boolean lockLiveAccount(UUID userId);

    /** The newest request that blocks a new one: every row except {@code FAILED}. */
    Optional<Instant> lastCountedRequestAt(UUID userId);

    void insertRequested(UUID id, UUID userId, Instant now);

    /** The account's newest exports first. */
    List<DataExport> newest(UUID userId, int limit);

    /** The oldest {@code REQUESTED} row; no lock is kept (see {@link BuildExport}). */
    Optional<Claimed> claimNextRequested();

    Optional<Recipient> findRecipient(UUID userId);

    /** {@code REQUESTED} to {@code READY}; false when the row is no longer {@code REQUESTED}. */
    boolean markReady(UUID id, String fileKey, Instant readyAt, Instant expiresAt);

    /** {@code REQUESTED} to {@code FAILED}. */
    void markFailed(UUID id, Instant now);

    /** Consumes the unused, unexpired {@code EXPORT_DOWNLOAD} token in one conditional {@code UPDATE}. */
    Optional<Grant> consumeDownloadToken(String tokenHash, Instant now);

    /** The account's own {@code READY} export that has not expired. */
    Optional<DataExport> findReady(UUID exportId, UUID userId, Instant now);

    /** {@code READY} to {@code EXPIRED} right now (the file was downloaded). */
    void expireNow(UUID exportId, Instant now);

    /**
     * {@code EXPIRED} to {@code FAILED} when the stream of a download ended before the last byte, so the 24-hour rule does
     * not count it and the member may ask again; the file stays for the clean-up. False when the row was not {@code EXPIRED}.
     */
    boolean markDownloadFailed(UUID exportId, Instant now);

    /** {@code READY} rows past their {@code expires_at} become {@code EXPIRED}; returns how many. */
    int expireDue(Instant now);

    /**
     * {@code EXPIRED} rows (and {@code FAILED} ones whose download was cut) whose file may still exist and whose
     * {@code expires_at} is at or before {@code expiredBy}, at most {@code limit}.
     */
    List<DataExport> withFilesToDelete(int limit, Instant expiredBy);

    void clearFileKey(UUID exportId, Instant now);
}
