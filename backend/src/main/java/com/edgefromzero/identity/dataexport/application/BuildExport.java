package com.edgefromzero.identity.dataexport.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.dataexport.application.DataExportEvents.ExportReady;
import com.edgefromzero.identity.dataexport.domain.ExportRules;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * IDN-12: builds the ZIP of one {@code REQUESTED} export (job {@code identity.exports}). Not transactional itself: a
 * short transaction reads the oldest row, the ZIP is built into a temp file and stored with no transaction open, and a
 * second short transaction marks the row {@code READY}, issues the single-use token and writes the sensitive event and
 * the audit entry together. Any failure marks the row {@code FAILED}, so the member may ask again.
 *
 * <p>No row lock is held during the build: the job's ShedLock lock keeps two runs apart, and should two ever build the
 * same row, only one {@code markReady} (a conditional {@code UPDATE}) wins and the other run deletes its file.
 */
@Service
public class BuildExport {

    private static final Logger log = LoggerFactory.getLogger(BuildExport.class);

    private final ExportStore store;
    private final OneTimeTokenStore tokens;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final FileStorage storage;
    private final ExportArchive archive;
    private final Clock clock;
    private final String publicUrl;
    private final TransactionTemplate transactions;

    public BuildExport(
            ExportStore store,
            OneTimeTokenStore tokens,
            OutboxPublisher outbox,
            AuditRecorder audit,
            FileStorage storage,
            List<PersonalDataExporter> exporters,
            ObjectMapper mapper,
            Clock clock,
            PlatformTransactionManager transactionManager,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.tokens = tokens;
        this.outbox = outbox;
        this.audit = audit;
        this.storage = storage;
        this.archive = new ExportArchive(exporters, storage, mapper);
        this.clock = clock;
        this.publicUrl = publicUrl;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Builds the oldest requested export; false when there was none. */
    public boolean buildNext() {
        var claimed = transactions.execute(status -> store.claimNextRequested().orElse(null));
        if (claimed == null) {
            return false;
        }
        StorageKey key = null;
        Path temp = null;
        try {
            temp = Files.createTempFile("efz-export-", ".zip");
            archive.write(temp, claimed.userId());
            key = new StorageKey("private/" + DataExportEvents.KEY_PREFIX + "/exports/"
                    + clock.instant().atZone(ZoneOffset.UTC).getYear() + "/" + Ids.newId() + ".zip");
            try (var in = Files.newInputStream(temp)) {
                storage.put(key, in, Files.size(temp));
            }
            var stored = key;
            var published = Boolean.TRUE.equals(transactions.execute(status -> finish(claimed, stored)));
            if (!published) {
                storage.delete(key);
            }
        } catch (IOException | RuntimeException e) {
            log.error("Data export {} failed", claimed.id(), e);
            fail(claimed, key);
        } finally {
            deleteQuietly(temp);
        }
        return true;
    }

    /** One transaction: READY, token, sensitive event, audit. False when nothing was published (the file goes). */
    private boolean finish(ExportStore.Claimed claimed, StorageKey key) {
        var now = clock.instant();
        var recipient = store.findRecipient(claimed.userId()).orElse(null);
        if (recipient == null || recipient.email() == null) {
            store.markFailed(claimed.id(), now);
            return false;
        }
        var expiresAt = ExportRules.expiresAt(now);
        if (!store.markReady(claimed.id(), key.value(), now, expiresAt)) {
            return false;
        }
        tokens.expireUnused(claimed.userId(), TokenPurpose.EXPORT_DOWNLOAD, now);
        var issued = OneTimeToken.issue(
                TokenPurpose.EXPORT_DOWNLOAD,
                claimed.userId(),
                "{\"exportId\":\"" + claimed.id() + "\"}",
                now,
                ExportRules.LINK_LIFETIME);
        tokens.save(issued.token());
        outbox.publishSensitive(
                IdentityModuleConfig.SCHEMA,
                DataExportEvents.EXPORT_READY,
                1,
                new ExportReady(
                        claimed.userId(),
                        recipient.email(),
                        recipient.displayName(),
                        DataExportEvents.downloadLink(publicUrl, issued.raw()),
                        expiresAt));
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        claimed.userId(),
                        recipient.handle(),
                        DataExportEvents.EXPORTED_AUDIT_ACTION,
                        "user",
                        claimed.userId().toString(),
                        null,
                        null,
                        Map.of("exportId", claimed.id().toString()),
                        now));
        return true;
    }

    private void fail(ExportStore.Claimed claimed, StorageKey key) {
        try {
            transactions.executeWithoutResult(status -> store.markFailed(claimed.id(), clock.instant()));
        } finally {
            if (key != null) {
                storage.delete(key);
            }
        }
    }

    private static void deleteQuietly(Path temp) {
        if (temp != null) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException e) {
                log.warn("Could not delete the temp file {}", temp.getFileName(), e);
            }
        }
    }
}
