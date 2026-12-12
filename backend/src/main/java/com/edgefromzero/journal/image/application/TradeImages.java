package com.edgefromzero.journal.image.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.image.domain.Caption;
import com.edgefromzero.journal.image.domain.ImageKind;
import com.edgefromzero.journal.image.domain.ImageRejectedException;
import com.edgefromzero.journal.image.domain.ImageStage;
import com.edgefromzero.journal.image.domain.TradeImage;
import com.edgefromzero.journal.image.domain.TradingViewLinkInvalidException;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JRN-06: a Member's screenshots of a Trade ({@code JOURNAL_USE}), private to the owner (Phase 3 plan decision 19). An
 * upload goes through {@link ImageProcessor} (PNG or JPEG, at most 10 MB and 40 megapixels, re-encoded without EXIF) to
 * {@code private/journal/<yyyy>/<uuid>.<png or jpg>}; its bytes are added to {@code storage_usage} by one conditional
 * {@code UPDATE} against {@code quota.journalImageMb} in the upload's transaction; the file is written before the commit
 * and removed when the transaction rolls back, and a deleted image's file is removed after the commit. A TradingView
 * snapshot link is stored as a link and never requested. Every method reads or writes only the caller's rows: another
 * member's Trade answers {@code 404 TRADE_NOT_FOUND}, another member's image {@code 404 IMAGE_NOT_FOUND}, whatever the
 * caller's roles. Not audited, no event.
 */
@Service
public class TradeImages {

    /** The module prefix of every journal key: {@code private/journal/…}; a key is read back only with it. */
    public static final String KEY_PREFIX = "journal";

    private static final long MEGABYTE = 1024L * 1024;

    private final TradeImageStore images;
    private final StorageUsageStore usage;
    private final FileStorage storage;
    private final ImageProcessor processor;
    private final SiteSettings settings;
    private final Clock clock;

    public TradeImages(
            TradeImageStore images,
            StorageUsageStore usage,
            FileStorage storage,
            ImageProcessor processor,
            SiteSettings settings,
            Clock clock) {
        this.images = images;
        this.usage = usage;
        this.storage = storage;
        this.processor = processor;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Stores one PNG or JPEG (a clipboard paste is a PNG) at {@code stage}. Errors: {@code 400 IMAGE_INVALID},
     * {@code 413 IMAGE_TOO_LARGE}, {@code 404 TRADE_NOT_FOUND}, {@code 409 TRADE_IMAGE_LIMIT}, {@code 409 QUOTA_EXCEEDED}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeImageView uploadTradeImage(
            UUID member, UUID tradeId, InputStream upload, String stage, String caption) {
        var imageStage = domain(() -> ImageStage.of(stage));
        domain(() -> Caption.of(caption));
        var processed = processor.process(upload, ImageLimits.standard());
        var key = StorageKey.newKey(Area.PRIVATE, KEY_PREFIX, processed.format().extension(), clock);
        var now = clock.instant();
        var image = domain(() -> TradeImage.file(
                Ids.newId(),
                member,
                tradeId,
                imageStage,
                key.value(),
                processed.size(),
                processed.width(),
                processed.height(),
                caption,
                now));
        roomOnTrade(member, tradeId);
        if (!usage.add(member, processed.size(), quotaBytes(), now)) {
            throw new BusinessException(StorageErrorCode.QUOTA_EXCEEDED, "Your journal image storage is full.");
        }
        storage.put(key, new ByteArrayInputStream(processed.bytes()), processed.size());
        removeOnRollback(key);
        images.insert(image, member.toString());
        return TradeImageView.of(image);
    }

    /**
     * Adds a TradingView snapshot link at {@code stage}; it takes no quota. Errors: {@code 400 TRADINGVIEW_LINK_INVALID},
     * {@code 404 TRADE_NOT_FOUND}, {@code 409 TRADE_IMAGE_LIMIT}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeImageView addTradeImageLink(UUID member, UUID tradeId, String url, String stage, String caption) {
        var imageStage = domain(() -> ImageStage.of(stage));
        var image =
                domain(() -> TradeImage.link(Ids.newId(), member, tradeId, imageStage, url, caption, clock.instant()));
        roomOnTrade(member, tradeId);
        images.insert(image, member.toString());
        return TradeImageView.of(image);
    }

    /** The images of the caller's Trade by stage, then time added. Errors: {@code 404 TRADE_NOT_FOUND}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public List<TradeImageView> listTradeImages(UUID member, UUID tradeId) {
        if (!images.tradeExists(member, tradeId)) {
            throw tradeNotFound();
        }
        return images.listOf(member, tradeId).stream().map(TradeImageView::of).toList();
    }

    /** Moves the image to another stage or changes its caption. Errors: {@code 404 IMAGE_NOT_FOUND}, {@code 400}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeImageView updateTradeImage(UUID member, UUID id, String stage, String caption) {
        var image = owned(member, id);
        var edited = domain(() -> image.edited(ImageStage.of(stage), caption, clock.instant()));
        images.update(edited, member.toString());
        return TradeImageView.of(edited);
    }

    /**
     * The bytes of the caller's image file: the owner is checked before the file is opened, and the stored key is read
     * only with the journal prefix in the private area. A link, another member's image or a missing file is
     * {@code 404 IMAGE_NOT_FOUND}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public ImageContent getTradeImageContent(UUID member, UUID id) {
        var image = owned(member, id);
        if (image.kind() != ImageKind.FILE) {
            throw imageNotFound();
        }
        var key = StorageKey.parse(image.fileKey(), KEY_PREFIX);
        if (key.area() != Area.PRIVATE) {
            throw imageNotFound();
        }
        var contentType = key.value().endsWith(".png") ? "image/png" : "image/jpeg";
        try {
            return new ImageContent(storage.open(key), contentType, image.bytes());
        } catch (BusinessException missing) {
            if (missing.errorCode() == CommonErrorCode.NOT_FOUND) {
                throw imageNotFound();
            }
            throw missing;
        }
    }

    /** Deletes the image; its bytes leave the usage now and its file after the commit. Errors: {@code 404}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public void deleteTradeImage(UUID member, UUID id) {
        var deleted = images.deleteOwned(member, id).orElseThrow(TradeImages::imageNotFound);
        TradeImageFiles.release(usage, storage, member, List.of(deleted), clock.instant());
    }

    /** The caller's journal image usage and the quota, in bytes. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public JournalStorageView getJournalStorage(UUID member) {
        return new JournalStorageView(usage.used(member, KEY_PREFIX), quotaBytes());
    }

    private long quotaBytes() {
        return settings.get(SiteSettingKeys.QUOTA_JOURNAL_IMAGE_MB) * MEGABYTE;
    }

    /** Locks the caller's Trade (404 when not theirs) and refuses a 21st image. */
    private void roomOnTrade(UUID member, UUID tradeId) {
        if (!images.lockOwnedTrade(member, tradeId)) {
            throw tradeNotFound();
        }
        if (images.countOf(member, tradeId) >= TradeImage.MAX_PER_TRADE) {
            throw new BusinessException(
                    ImageErrorCode.TRADE_IMAGE_LIMIT,
                    "A trade holds at most " + TradeImage.MAX_PER_TRADE + " images; delete one first.");
        }
    }

    private TradeImage owned(UUID member, UUID id) {
        return images.findOwned(member, id).orElseThrow(TradeImages::imageNotFound);
    }

    /** A file written in this transaction is removed again when it does not commit. */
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

    /** Runs a step of the domain and answers its refusals with their codes. */
    private static <T> T domain(Supplier<T> step) {
        try {
            return step.get();
        } catch (ImageRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        } catch (TradingViewLinkInvalidException link) {
            throw new BusinessException(ImageErrorCode.TRADINGVIEW_LINK_INVALID, link.getMessage());
        }
    }

    private static BusinessException tradeNotFound() {
        return new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
    }

    private static BusinessException imageNotFound() {
        return new BusinessException(ImageErrorCode.IMAGE_NOT_FOUND, "Image not found.");
    }
}
