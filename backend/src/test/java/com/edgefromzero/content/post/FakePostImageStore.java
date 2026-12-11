package com.edgefromzero.content.post;

import com.edgefromzero.content.post.application.PostImageStore;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** {@link PostImageStore} in memory; {@link #lockOrphans} answers what {@link #orphans} holds (the SQL is the IT's). */
public class FakePostImageStore implements PostImageStore {

    private final Map<String, PostImage> byKey = new LinkedHashMap<>();
    private List<Orphan> orphans = List.of();

    public PostImage put(String key, String createdBy, long bytes) {
        var image = new PostImage(UUID.randomUUID(), key, null, 10, 10, bytes, null, Instant.now(), createdBy);
        byKey.put(key, image);
        return image;
    }

    public PostImage find(String key) {
        return byKey.get(key);
    }

    public List<PostImage> all() {
        return List.copyOf(byKey.values());
    }

    public void orphans(List<Orphan> next) {
        orphans = List.copyOf(next);
    }

    @Override
    public void insert(PostImage image) {
        byKey.put(image.fileKey(), image);
    }

    @Override
    public long used(UUID userId, String module) {
        return byKey.values().stream()
                .filter(image -> image.createdBy().equals(userId.toString()))
                .mapToLong(PostImage::bytes)
                .sum();
    }

    @Override
    public boolean exists(String fileKey) {
        return byKey.containsKey(fileKey);
    }

    @Override
    public int attach(UUID postId, Collection<String> fileKeys, String actor, Instant at) {
        var changed = 0;
        for (var key : fileKeys) {
            var image = byKey.get(key);
            if (image != null && image.postId() == null) {
                byKey.put(
                        key,
                        new PostImage(
                                image.id(),
                                key,
                                image.alt(),
                                image.width(),
                                image.height(),
                                image.bytes(),
                                postId,
                                image.createdAt(),
                                image.createdBy()));
                changed++;
            }
        }
        return changed;
    }

    @Override
    public List<PostImage> recent(UUID uploader, UUID postId, int limit) {
        return byKey.values().stream()
                .filter(image -> image.createdBy().equals(uploader.toString())
                        || (postId != null && Objects.equals(image.postId(), postId)))
                .sorted(Comparator.comparing(PostImage::createdAt).reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public List<Orphan> lockOrphans(Instant before, int limit) {
        return orphans.stream().limit(limit).toList();
    }

    @Override
    public void delete(Collection<UUID> ids) {
        byKey.values().removeIf(image -> ids.contains(image.id()));
        orphans = orphans.stream().filter(o -> !ids.contains(o.id())).toList();
    }

    @Override
    public List<PostImage> uploadedBy(UUID userId) {
        return byKey.values().stream()
                .filter(image -> image.createdBy().equals(userId.toString()))
                .toList();
    }
}
