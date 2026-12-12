package com.edgefromzero.forum.sharedtrade.application;

import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.moderation.application.ForumModeration;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.journal.facade.SharedTradeView;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-15: the Threads of the journal's Shared trades (ADR 0032), driven by the subscriber {@code forum.shared-trade} in
 * the system context, so no permission check. The post is read through {@code journal.facade.SharedTradeView}, never
 * from the event, and published as the journal rendered it. Each method joins the subscriber's transaction with its
 * inbox row.
 *
 * <ul>
 *   <li>Shared: one visible Thread in the System category "Trade reviews" with the owner as author, outside the
 *       Category's staff-only start and the trust-level limits; the owner becomes Watching through their Auto-watch
 *       setting and their Read position starts at 0. A share that is no longer {@code SHARED} (or gone) gets nothing.
 *   <li>Unshared: hides the Thread through FRM-08's hide (actor {@code system}, reason "Unshared by the author"); a
 *       Thread that is already hidden or not created yet is left as it is.
 * </ul>
 */
@Service
public class SharedTradePosts {

    static final String SYSTEM = "system";
    static final String UNSHARED_REASON = "Unshared by the author";

    private final SharedTradeThreadStore links;
    private final SharedTradeView sharedTrades;
    private final ThreadStore threads;
    private final CategoryStore categories;
    private final HtmlSanitizer sanitizer;
    private final ForumModeration moderation;
    private final Subscriptions subscriptions;
    private final ReadTracking reads;
    private final Clock clock;

    public SharedTradePosts(
            SharedTradeThreadStore links,
            SharedTradeView sharedTrades,
            ThreadStore threads,
            CategoryStore categories,
            HtmlSanitizer sanitizer,
            ForumModeration moderation,
            Subscriptions subscriptions,
            ReadTracking reads,
            Clock clock) {
        this.links = links;
        this.sharedTrades = sharedTrades;
        this.threads = threads;
        this.categories = categories;
        this.sanitizer = sanitizer;
        this.moderation = moderation;
        this.subscriptions = subscriptions;
        this.reads = reads;
        this.clock = clock;
    }

    /**
     * {@code journal.trade.shared}: creates the Thread once per share. A missing "Trade reviews" Category is an
     * {@link IllegalStateException}, so the event ends as a dead letter, never as a silent skip; a link that another
     * delivery wrote first rolls this one back.
     */
    @Transactional
    public void tradeShared(UUID shareId) {
        var share = sharedTrades.find(shareId).filter(SharedTradeView.SharedTrade::shared);
        if (share.isEmpty() || links.threadOf(shareId).isPresent()) {
            return;
        }
        var category = categories.systemCategory(SystemKey.TRADE_REVIEWS);
        var body = sanitizer.sanitize(share.get().bodyHtml(), SanitizerPolicy.FORUM);
        var content = ThreadContent.of(share.get().title(), body.html(), body.text());
        var owner = share.get().ownerId();
        var thread = Thread.start(Ids.newId(), threads.nextNumber(), category.id(), owner, content, clock.instant());
        threads.insert(thread, SYSTEM);
        if (!links.link(shareId, thread.id(), thread.createdAt())) {
            throw new IllegalStateException("Shared trade " + shareId + " got its Thread from another delivery");
        }
        subscriptions.autoWatch(owner, thread.id());
        reads.threadStarted(owner, thread.id(), thread.createdAt());
    }

    /** {@code journal.trade.unshared}: hides the share's Thread while it is visible. */
    @Transactional
    public void tradeUnshared(UUID shareId) {
        links.threadOf(shareId)
                .flatMap(threads::lockById)
                .filter(thread -> thread.activity().status() == ThreadStatus.VISIBLE)
                .ifPresent(thread -> moderation.hideThread(thread.id(), UNSHARED_REASON, ModerationActor.system()));
    }
}
