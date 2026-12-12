package com.edgefromzero.notification.newsletter.kitimport.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.NotificationModuleConfig;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import com.edgefromzero.notification.newsletter.kitimport.application.KitImportResult.KitImportRefusedRow;
import com.edgefromzero.notification.newsletter.kitimport.application.KitImportStore.KitRow;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitImportRejectedException;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitStatus;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitSubscriberFile;
import com.edgefromzero.notification.newsletter.kitimport.domain.KitSubscriberFile.KitSubscriber;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MIG-04 (ADR 0023, Phase 4 plan decision 16): an Administrator ({@code NEWSLETTER_SEND}, {@code mfa: true}) uploads
 * the Kit subscriber export, sees what the import would do (the dry run stores nothing) and imports it in one
 * transaction: new addresses become {@code CONFIRMED} or {@code UNSUBSCRIBED} Subscribers ({@code source} {@code kit}),
 * a {@code PENDING} row takes the Kit state, every other existing row is kept. No email is sent. The real import writes
 * the audit entry {@code newsletter.imported} with the counts only.
 */
@Service
public class ImportKitSubscribers {

    static final String IMPORTED = "newsletter.imported";
    static final String TARGET = "newsletter-import";

    private final KitImportStore store;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;

    ImportKitSubscribers(KitImportStore store, MemberDirectory members, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
    }

    /** What {@link #importKitSubscribers} would do with this file; reads only. */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional(readOnly = true)
    public KitImportResult dryRunKitImport(byte[] content, boolean assumeConfirmed) {
        var file = read(content, assumeConfirmed);
        var existing = store.statusesOf(
                file.subscribers().stream().map(s -> s.address().value()).toList());
        var confirmed = 0;
        var unsubscribed = 0;
        var upgraded = 0;
        for (var subscriber : file.subscribers()) {
            var status = existing.get(subscriber.address().value());
            if (status == SubscriberStatus.PENDING) {
                upgraded++;
            } else if (status == null && subscriber.status() == KitStatus.CONFIRMED) {
                confirmed++;
            } else if (status == null) {
                unsubscribed++;
            }
        }
        return result(true, file, confirmed, unsubscribed, upgraded);
    }

    /** The import: every row in one transaction, so a failure stores nothing. */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public KitImportResult importKitSubscribers(KitImportActor actor, byte[] content, boolean assumeConfirmed) {
        var file = read(content, assumeConfirmed);
        var now = clock.instant();
        var rows = file.subscribers().stream().map(s -> row(s, now)).toList();
        var written = store.upsert(rows, actor.id().toString(), now);
        var result = result(
                false, file, written.confirmedCreated(), written.unsubscribedCreated(), written.pendingUpgraded());
        audit.record(
                NotificationModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor),
                        IMPORTED,
                        TARGET,
                        Ids.newId().toString(),
                        actor.ip(),
                        Map.of(),
                        counts(result),
                        now));
        return result;
    }

    private static KitSubscriberFile read(byte[] content, boolean assumeConfirmed) {
        try {
            return KitSubscriberFile.read(content, assumeConfirmed);
        } catch (KitImportRejectedException e) {
            var code = e.reason() == KitImportRejectedException.Reason.TOO_LARGE
                    ? NotificationErrorCode.NEWSLETTER_IMPORT_TOO_LARGE
                    : NotificationErrorCode.NEWSLETTER_IMPORT_INVALID;
            throw new BusinessException(code, e.getMessage());
        }
    }

    /** A confirmed row keeps Kit's date (never later than now), else now; an unsubscribed row is dated now. */
    private static KitRow row(KitSubscriber subscriber, Instant now) {
        if (subscriber.status() == KitStatus.UNSUBSCRIBED) {
            return new KitRow(Ids.newId(), subscriber.address().value(), SubscriberStatus.UNSUBSCRIBED, null, now);
        }
        var date = subscriber.kitDate();
        var confirmedAt = date == null || date.isAfter(now) ? now : date;
        return new KitRow(Ids.newId(), subscriber.address().value(), SubscriberStatus.CONFIRMED, confirmedAt, null);
    }

    private static KitImportResult result(
            boolean dryRun, KitSubscriberFile file, int confirmed, int unsubscribed, int upgraded) {
        var unchanged = file.subscribers().size() - confirmed - unsubscribed - upgraded;
        return new KitImportResult(
                dryRun,
                file.rows(),
                confirmed,
                unsubscribed,
                upgraded,
                unchanged,
                file.skippedUnconfirmed(),
                file.duplicatesMerged(),
                file.refusedCount(),
                file.refused().stream()
                        .map(r -> new KitImportRefusedRow(r.line(), r.reason()))
                        .toList());
    }

    private static Map<String, Object> counts(KitImportResult result) {
        var counts = new LinkedHashMap<String, Object>();
        counts.put("rows", result.rows());
        counts.put("confirmedCreated", result.confirmedCreated());
        counts.put("unsubscribedCreated", result.unsubscribedCreated());
        counts.put("pendingUpgraded", result.pendingUpgraded());
        counts.put("existingUnchanged", result.existingUnchanged());
        counts.put("skippedUnconfirmed", result.skippedUnconfirmed());
        counts.put("duplicatesMerged", result.duplicatesMerged());
        counts.put("refusedCount", result.refusedCount());
        return counts;
    }

    private String label(KitImportActor actor) {
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return member == null ? actor.id().toString() : member.handle();
    }
}
