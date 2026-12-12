package com.edgefromzero.journal.share.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.storage.AfterCommitDeletion;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.forum.facade.SharedTradeThreads;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.journal.JournalModuleConfig;
import com.edgefromzero.journal.image.application.TradeImages;
import com.edgefromzero.journal.share.domain.SharedTrade;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What every share and unshare writes in the caller's transaction (decision 30): the audit entry {@code trade.shared} or
 * {@code trade.unshared} as {@code journal.audit.recorded} (actor, target {@code shared-trade}/id, no journal content)
 * and the event {@code journal.trade.shared} or {@code journal.trade.unshared}; an unshare also deletes the public image
 * copies after the commit. Used by the owner's requests, the Trade deletion and the account deletion.
 */
@Component
class ShareRecords {

    static final String TARGET = "shared-trade";
    static final String SHARED = "trade.shared";
    static final String UNSHARED = "trade.unshared";
    static final String SYSTEM = "system";

    private final SharedTradeStore store;
    private final AuditRecorder audit;
    private final OutboxPublisher outbox;
    private final FileStorage storage;
    private final MemberDirectory members;
    private final SharedTradeThreads threads;

    ShareRecords(
            SharedTradeStore store,
            AuditRecorder audit,
            OutboxPublisher outbox,
            FileStorage storage,
            MemberDirectory members,
            SharedTradeThreads threads) {
        this.store = store;
        this.audit = audit;
        this.outbox = outbox;
        this.storage = storage;
        this.members = members;
        this.threads = threads;
    }

    /** Who acted: the owner (by handle) or {@code system} (the account deletion). */
    record Actor(UUID id, String label) {

        static Actor system() {
            return new Actor(null, SYSTEM);
        }
    }

    /** The owner as the audit names them: their handle, or the account id when the directory no longer knows them. */
    Actor owner(UUID member) {
        var found = members.find(Set.of(member)).get(member);
        return new Actor(member, found == null ? member.toString() : found.handle());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void shared(SharedTrade share, Actor actor) {
        record(actor, SHARED, share.id(), null, share.sharedAt());
        outbox.publish(
                JournalModuleConfig.SCHEMA,
                ShareEvents.SHARED,
                ShareEvents.VERSION,
                new ShareEvents.ShareChanged(share.id(), share.userId()));
    }

    /** Unshares a {@code SHARED} share now: status, audit (with the Thread's number when known), event, files. */
    @Transactional(propagation = Propagation.MANDATORY)
    SharedTrade unshare(SharedTrade share, Actor actor, Instant now) {
        var unshared = share.unshared(now);
        store.markUnshared(unshared);
        var thread = threads.threadsOf(Set.of(share.id())).get(share.id());
        record(actor, UNSHARED, share.id(), thread == null ? null : Map.of("threadNumber", thread.number()), now);
        outbox.publish(
                JournalModuleConfig.SCHEMA,
                ShareEvents.UNSHARED,
                ShareEvents.VERSION,
                new ShareEvents.ShareChanged(share.id(), share.userId()));
        share.projection()
                .imageKeys()
                .forEach(key -> AfterCommitDeletion.delete(storage, StorageKey.parse(key, TradeImages.KEY_PREFIX)));
        return unshared;
    }

    private void record(Actor actor, String action, UUID shareId, Map<String, Object> after, Instant at) {
        audit.record(
                JournalModuleConfig.SCHEMA,
                new AuditEntry(actor.id(), actor.label(), action, TARGET, shareId.toString(), null, null, after, at));
    }
}
