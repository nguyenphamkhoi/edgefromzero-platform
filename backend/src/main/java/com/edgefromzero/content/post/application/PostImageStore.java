package com.edgefromzero.content.post.application;

import com.edgefromzero.common.storage.StorageQuota;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The rows of {@code content.post_images} (CMS-07). As the content module's {@link StorageQuota} it counts the bytes one
 * uploader stores ({@code created_by}).
 */
public interface PostImageStore extends StorageQuota {

    /** One stored image; {@code postId} is null until a saved Post refers to it. */
    record PostImage(
            UUID id,
            String fileKey,
            String alt,
            int width,
            int height,
            long bytes,
            UUID postId,
            Instant createdAt,
            String createdBy) {}

    /** An image the sweep may delete: its row id and file key. */
    record Orphan(UUID id, String fileKey) {}

    void insert(PostImage image);

    boolean exists(String fileKey);

    /** Sets {@code post_id} on the rows of these keys that no Post holds yet; the number of rows changed. */
    int attach(UUID postId, Collection<String> fileKeys, String actor, Instant at);

    /** The uploader's images and the Post's ({@code postId} may be null), newest first, at most {@code limit}. */
    List<PostImage> recent(UUID uploader, UUID postId, int limit);

    /**
     * Locks (skipping rows locked by another run) at most {@code limit} rows created before {@code before} that no Post
     * body, Cover, Revision body or Site page body refers to, oldest first.
     */
    List<Orphan> lockOrphans(Instant before, int limit);

    void delete(Collection<UUID> ids);

    /** Every image the member uploaded, oldest first (data export). */
    List<PostImage> uploadedBy(UUID userId);
}
