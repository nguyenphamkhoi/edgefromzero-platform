package com.edgefromzero.forum.antispam.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.QuotaGuard;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ForumWriters;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * FRM-14: a Member uploads an image for a Thread or Reply (ADR 0010, Phase 2 decision 38). Only a writer who may post
 * images (trust level from {@code forum.limits.imageMinLevel}, a Moderator always; {@code 403 IMAGES_NOT_ALLOWED}), at
 * most {@value #PER_HOUR} uploads an hour counted from their own rows ({@code 429}), re-encoded by
 * {@link ImageProcessor} (at most 10 MB), the quota {@code quota.forumImageMb} checked before the write with
 * {@link QuotaGuard}, the key {@code public/forum/<yyyy>/<uuid>.<ext>} generated here and the row written in the same
 * transaction; a rolled-back transaction removes the file.
 */
@Service
public class ForumImages {

    public static final String KEY_PREFIX = "forum";
    public static final int PER_HOUR = 20;
    private static final Duration HOUR = Duration.ofHours(1);
    private static final long MEGABYTE = 1024L * 1024;

    private final ForumImageStore images;
    private final ForumWriters writers;
    private final PostingGuard guard;
    private final FileStorage storage;
    private final ImageProcessor processor;
    private final SiteSettings settings;
    private final Clock clock;

    public ForumImages(
            ForumImageStore images,
            ForumWriters writers,
            PostingGuard guard,
            FileStorage storage,
            ImageProcessor processor,
            SiteSettings settings,
            Clock clock) {
        this.images = images;
        this.writers = writers;
        this.guard = guard;
        this.storage = storage;
        this.processor = processor;
        this.settings = settings;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ForumImageView uploadForumImage(ForumActor actor, InputStream upload) {
        var writer = writers.checkMayWrite(actor.id());
        if (!guard.imagesAllowed(actor, writer)) {
            throw new BusinessException(
                    AntiSpamErrorCode.UPLOAD_IMAGES_NOT_ALLOWED, "Your trust level does not allow images yet.");
        }
        var now = clock.instant();
        var recent = images.uploadedSince(actor.id(), now.minus(HOUR));
        if (recent.count() >= PER_HOUR) {
            var oldest = recent.oldest() == null ? now : recent.oldest();
            var wait = Duration.between(now, oldest.plus(HOUR));
            throw new RateLimitedException(wait.getSeconds() + (wait.getNano() > 0 ? 1 : 0));
        }
        var image = processor.process(upload, ImageLimits.standard());
        var limit = settings.get(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB) * MEGABYTE;
        QuotaGuard.check(images.usedBytes(actor.id()), image.size(), limit);
        var key = StorageKey.newKey(Area.PUBLIC, KEY_PREFIX, image.format().extension(), clock);
        storage.put(key, new ByteArrayInputStream(image.bytes()), image.size());
        removeOnRollback(key);
        try {
            images.insert(new ForumImageStore.ForumImage(
                    Ids.newId(), actor.id(), key.value(), image.size(), image.width(), image.height(), now));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
        return new ForumImageView(key.value(), key.publicUrl());
    }

    /** A commit that fails after this method returned must not leave the file behind. */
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
