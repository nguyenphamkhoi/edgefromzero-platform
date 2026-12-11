package com.edgefromzero.content.post.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.QuotaGuard;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.ContentModuleConfig;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * CMS-07: an Author uploads an image for a Post body or Cover. The upload goes through {@link ImageProcessor} (magic
 * bytes, 10 MB and 40 megapixels before decoding, re-encoded without metadata), the uploader's quota
 * ({@code quota.contentImageMb}) is checked before the write, the key is generated here
 * ({@code public/content/<yyyy>/<uuid>.<ext>}) and the row is written in the same transaction; a rolled-back transaction
 * removes the file. Images are public by design ({@code /media/} is served without a check).
 */
@Service
public class PostImages {

    public static final int ALT_MAX = 200;
    public static final int MAX_RECENT = 100;
    private static final long MEGABYTE = 1024L * 1024;

    private final PostImageStore images;
    private final PostStore posts;
    private final FileStorage storage;
    private final ImageProcessor processor;
    private final SiteSettings settings;
    private final Clock clock;

    public PostImages(
            PostImageStore images,
            PostStore posts,
            FileStorage storage,
            ImageProcessor processor,
            SiteSettings settings,
            Clock clock) {
        this.images = images;
        this.posts = posts;
        this.storage = storage;
        this.processor = processor;
        this.settings = settings;
        this.clock = clock;
    }

    /** Stores one PNG or JPEG; {@code alt} is optional here (at most 200), the body's {@code <img alt>} is checked later. */
    @PreAuthorize("hasAuthority('POST_IMAGE_UPLOAD')")
    @Transactional
    public PostImageView uploadPostImage(Editor uploader, InputStream upload, String alt) {
        var cleanAlt = alt == null || alt.isBlank() ? null : alt.strip();
        if (cleanAlt != null && cleanAlt.codePointCount(0, cleanAlt.length()) > ALT_MAX) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "alt must be at most 200 characters.");
        }
        var image = processor.process(upload, ImageLimits.standard());
        var limit = settings.get(SiteSettingKeys.QUOTA_CONTENT_IMAGE_MB) * MEGABYTE;
        QuotaGuard.check(images.used(uploader.id(), ContentModuleConfig.SCHEMA), image.size(), limit);
        var key = StorageKey.newKey(
                Area.PUBLIC, ManagePosts.KEY_PREFIX, image.format().extension(), clock);
        var now = clock.instant();
        var row = new PostImageStore.PostImage(
                Ids.newId(),
                key.value(),
                cleanAlt,
                image.width(),
                image.height(),
                image.size(),
                null,
                now,
                uploader.id().toString());
        storage.put(key, new ByteArrayInputStream(image.bytes()), image.size());
        removeOnRollback(key);
        try {
            images.insert(row);
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
        return view(row);
    }

    /**
     * The cover picker's choices: the caller's own uploads and, with {@code postId}, the images that Post holds (another
     * Author's Post answers {@code 404}), newest first, at most {@code size} (1 to 100).
     */
    @PreAuthorize("hasAuthority('POST_IMAGE_UPLOAD')")
    @Transactional(readOnly = true)
    public List<PostImageView> listRecentPostImages(Editor editor, UUID postId, int size) {
        if (size < 1 || size > MAX_RECENT) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "size must be 1 to 100.");
        }
        if (postId != null) {
            posts.findById(postId)
                    .filter(post -> post.reachableBy(editor.id(), editor.seesAll()))
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
        }
        return images.recent(editor.id(), postId, size).stream()
                .map(PostImages::view)
                .toList();
    }

    static PostImageView view(PostImageStore.PostImage image) {
        var key = new StorageKey(image.fileKey());
        return new PostImageView(
                image.id(),
                key.value(),
                key.publicUrl(),
                image.width(),
                image.height(),
                image.bytes(),
                image.alt(),
                image.createdAt());
    }

    /** A commit that fails after this method returned must not leave the file behind (CMS-07 section 5). */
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
