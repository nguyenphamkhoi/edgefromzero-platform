package com.edgefromzero.forum.antispam;

import com.edgefromzero.forum.antispam.application.ForumImageStore;
import com.edgefromzero.forum.antispam.application.PostingStore.Counted;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** {@code forum.images} in memory. */
public class FakeForumImageStore implements ForumImageStore {

    private final List<ForumImage> rows = new ArrayList<>();

    @Override
    public void insert(ForumImage image) {
        rows.add(image);
    }

    @Override
    public long usedBytes(UUID userId) {
        return rows.stream()
                .filter(r -> r.userId().equals(userId))
                .mapToLong(ForumImage::bytes)
                .sum();
    }

    @Override
    public Counted uploadedSince(UUID userId, Instant since) {
        var times = rows.stream()
                .filter(r -> r.userId().equals(userId) && !r.createdAt().isBefore(since))
                .map(ForumImage::createdAt)
                .toList();
        return new Counted(times.size(), times.stream().min(Instant::compareTo).orElse(null));
    }

    @Override
    public Set<String> ownedBy(UUID userId, Set<String> keys) {
        return rows.stream()
                .filter(r -> r.userId().equals(userId) && keys.contains(r.fileKey()))
                .map(ForumImage::fileKey)
                .collect(Collectors.toSet());
    }

    @Override
    public List<ExportedImage> uploadedBy(UUID userId) {
        return rows.stream()
                .filter(r -> r.userId().equals(userId))
                .sorted(Comparator.comparing(ForumImage::createdAt))
                .map(r -> new ExportedImage(
                        "/media/" + r.fileKey().substring("public/".length()),
                        r.bytes(),
                        r.width(),
                        r.height(),
                        r.createdAt()))
                .toList();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var before = rows.size();
        rows.removeIf(r -> r.userId().equals(userId));
        return before - rows.size();
    }
}
