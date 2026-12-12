package com.edgefromzero.journal.share.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.ProcessedImage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.forum.facade.SharedTradeThreads;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.journal.image.application.TradeImages;
import com.edgefromzero.journal.image.domain.TradeImage;
import com.edgefromzero.journal.share.domain.ShareStatus;
import com.edgefromzero.journal.share.domain.SharedTrade;
import com.edgefromzero.journal.share.domain.SharedTradePost;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JRN-15: the owner shares one closed Trade as an anonymised forum Thread (ADR 0024, ADR 0032, decisions 28–30). The
 * journal renders the post once ({@link SharePostRenderer}); the preview is that post without its image elements, the
 * share stores it with the public image copies and writes {@code journal.trade.shared}, which the forum turns into a
 * Thread. Sharing needs {@code JOURNAL_USE} and {@code FORUM_PARTICIPATE} and no active Mute. Every method reads or
 * writes only the caller's rows: another member's Trade, image or share is {@code 404}, whatever the caller's roles.
 */
@Service
public class TradeShares {

    /** The largest page of {@link #listMyShares}. */
    public static final int MAX_SIZE = 100;

    private static final String SHARE_PERMISSIONS = "hasAuthority('JOURNAL_USE') and hasAuthority('FORUM_PARTICIPATE')";

    private final SharePostRenderer renderer;
    private final SharedTradeStore store;
    private final ShareRecords records;
    private final HtmlSanitizer sanitizer;
    private final FileStorage storage;
    private final ImageProcessor processor;
    private final MemberDirectory members;
    private final SharedTradeThreads threads;
    private final Clock clock;

    TradeShares(
            SharePostRenderer renderer,
            SharedTradeStore store,
            ShareRecords records,
            HtmlSanitizer sanitizer,
            FileStorage storage,
            ImageProcessor processor,
            MemberDirectory members,
            SharedTradeThreads threads,
            Clock clock) {
        this.renderer = renderer;
        this.store = store;
        this.records = records;
        this.sanitizer = sanitizer;
        this.storage = storage;
        this.processor = processor;
        this.members = members;
        this.threads = threads;
        this.clock = clock;
    }

    /** The exact post, nothing stored. Errors: {@code 400}, {@code 404 TRADE_NOT_FOUND|IMAGE_NOT_FOUND}, {@code 409}. */
    @PreAuthorize(SHARE_PERMISSIONS)
    @Transactional(readOnly = true)
    public TradeSharePreview previewTradeShare(UUID member, UUID tradeId, List<String> fields, List<UUID> imageIds) {
        var rendered = renderer.render(member, tradeId, fields, imageIds);
        return new TradeSharePreview(
                rendered.title(),
                rendered.bodyHtml(),
                rendered.images().stream()
                        .map(image -> new TradeSharePreview.SharePreviewImage(
                                image.id(), image.stage().name()))
                        .toList());
    }

    /**
     * Stores the Shared trade with its public image copies, the audit entry and {@code journal.trade.shared} in one
     * transaction; the copies are removed again when it rolls back. Errors: the preview's, {@code 403 MEMBER_MUTED},
     * {@code 409 TRADE_ALREADY_SHARED}.
     */
    @PreAuthorize(SHARE_PERMISSIONS)
    @Transactional
    public TradeShareView shareTrade(UUID member, UUID tradeId, List<String> fields, List<UUID> imageIds) {
        if (store.lockTrade(member, tradeId).isEmpty()) {
            throw new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
        }
        var rendered = renderer.render(member, tradeId, fields, imageIds);
        var owner = members.find(Set.of(member)).get(member);
        if (owner != null && owner.muted()) {
            throw new BusinessException(
                    ShareErrorCode.MEMBER_MUTED, "You are muted for now, so you cannot post to the forum.");
        }
        if (store.sharedExists(tradeId)) {
            throw new BusinessException(
                    ShareErrorCode.TRADE_ALREADY_SHARED, "This trade is already shared; unshare it first.");
        }
        var copies = new ArrayList<String>();
        var postImages = new ArrayList<SharedTradePost.Image>();
        for (var image : rendered.images()) {
            var key = publicCopy(image);
            copies.add(key.value());
            postImages.add(new SharedTradePost.Image(key.publicUrl(), SharePostRenderer.stageLabel(image.stage())));
        }
        var body = rendered.bodyHtml();
        if (!postImages.isEmpty()) {
            body = body
                    + sanitizer
                            .sanitize(SharedTradePost.images(postImages), SanitizerPolicy.FORUM)
                            .html();
        }
        var share = SharedTrade.shared(
                Ids.newId(),
                member,
                tradeId,
                new SharedTrade.Projection(rendered.title(), body, copies),
                clock.instant());
        store.insert(share);
        records.shared(share, owner == null ? records.owner(member) : new ShareRecords.Actor(member, owner.handle()));
        return TradeShareView.of(share, null);
    }

    /** One page of the caller's shares, newest first, with the visible Thread of each (one forum call per page). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradeSharePage listMyShares(UUID member, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        var shares = store.pageOf(member, page, size);
        var refs = shares.isEmpty()
                ? Map.<UUID, SharedTradeThreads.ThreadRef>of()
                : threads.threadsOf(shares.stream().map(SharedTrade::id).collect(Collectors.toSet()));
        var items = shares.stream()
                .map(share -> {
                    var ref = refs.get(share.id());
                    return TradeShareView.of(
                            share, ref == null ? null : new TradeShareView.SharedThreadLink(ref.number(), ref.slug()));
                })
                .toList();
        return new TradeSharePage(items, page, size, store.count(member));
    }

    /**
     * Unshares the caller's share: status, audit, {@code journal.trade.unshared} in one transaction, the public copies
     * deleted after the commit; the forum hides the Thread. Errors: {@code 404 SHARE_NOT_FOUND},
     * {@code 409 SHARE_ALREADY_UNSHARED}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeShareView unshareTrade(UUID member, UUID id) {
        var share = store.lockOwned(member, id)
                .orElseThrow(() -> new BusinessException(ShareErrorCode.SHARE_NOT_FOUND, "Shared trade not found."));
        if (share.status() != ShareStatus.SHARED) {
            throw new BusinessException(ShareErrorCode.SHARE_ALREADY_UNSHARED, "This trade is already unshared.");
        }
        var unshared = records.unshare(share, records.owner(member), clock.instant());
        return TradeShareView.of(unshared, null);
    }

    /** A re-encoded copy (no EXIF) of the private original in {@code public/journal/<yyyy>/}, removed on rollback. */
    private StorageKey publicCopy(TradeImage image) {
        var original = StorageKey.parse(image.fileKey(), TradeImages.KEY_PREFIX);
        ProcessedImage processed;
        try (var input = storage.open(original)) {
            processed = processor.process(input, ImageLimits.standard());
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the image " + image.id(), e);
        }
        var key = StorageKey.newKey(
                Area.PUBLIC, TradeImages.KEY_PREFIX, processed.format().extension(), clock);
        storage.put(key, new ByteArrayInputStream(processed.bytes()), processed.size());
        removeOnRollback(key);
        return key;
    }

    private void removeOnRollback(StorageKey key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.delete(key);
                    }
                }
            });
        }
    }
}
