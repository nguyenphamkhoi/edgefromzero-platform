package com.edgefromzero.content.progress;

import com.edgefromzero.content.progress.application.ReadingProgressExport.ExportedReadingProgress;
import com.edgefromzero.content.progress.application.ReadingProgressItem;
import com.edgefromzero.content.progress.application.ReadingProgressStore;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link ReadingProgressStore} with the same rules as the SQL one. */
public class FakeReadingProgressStore implements ReadingProgressStore {

    public record Key(UUID member, UUID postId) {}

    public record FakePost(String slug, String status, UUID seriesId) {}

    public final Map<UUID, FakePost> posts = new HashMap<>();
    public final Map<String, UUID> series = new HashMap<>();
    public final Map<Key, Instant> rows = new HashMap<>();

    public UUID post(String slug, String status, UUID seriesId) {
        var id = UUID.randomUUID();
        posts.put(id, new FakePost(slug, status, seriesId));
        return id;
    }

    @Override
    public Optional<String> statusOf(UUID postId) {
        return Optional.ofNullable(posts.get(postId)).map(FakePost::status);
    }

    @Override
    public Optional<UUID> findSeriesId(String slug) {
        return Optional.ofNullable(series.get(slug));
    }

    @Override
    public void mark(UUID member, UUID postId, Instant readAt) {
        rows.putIfAbsent(new Key(member, postId), readAt);
    }

    @Override
    public void unmark(UUID member, UUID postId) {
        rows.remove(new Key(member, postId));
    }

    private List<ReadingProgressItem> matching(UUID member, UUID seriesId, UUID postId) {
        return rows.entrySet().stream()
                .filter(e -> e.getKey().member().equals(member))
                .filter(e -> postId == null || e.getKey().postId().equals(postId))
                .filter(e -> "PUBLISHED".equals(posts.get(e.getKey().postId()).status()))
                .filter(e -> seriesId == null
                        || Objects.equals(
                                seriesId, posts.get(e.getKey().postId()).seriesId()))
                .map(e -> new ReadingProgressItem(
                        e.getKey().postId(), posts.get(e.getKey().postId()).slug(), e.getValue()))
                .sorted(Comparator.comparing(ReadingProgressItem::readAt)
                        .thenComparing(ReadingProgressItem::postId)
                        .reversed())
                .toList();
    }

    @Override
    public List<ReadingProgressItem> pageOf(UUID member, UUID seriesId, UUID postId, int page, int size) {
        return matching(member, seriesId, postId).stream()
                .skip((long) page * size)
                .limit(size)
                .toList();
    }

    @Override
    public long countOf(UUID member, UUID seriesId, UUID postId) {
        return matching(member, seriesId, postId).size();
    }

    @Override
    public List<ExportedReadingProgress> allOf(UUID member) {
        return rows.entrySet().stream()
                .filter(e -> e.getKey().member().equals(member))
                .sorted(Map.Entry.comparingByValue())
                .map(e -> new ExportedReadingProgress(
                        posts.get(e.getKey().postId()).slug(), e.getValue()))
                .toList();
    }

    @Override
    public int deleteOf(UUID member) {
        var before = rows.size();
        rows.keySet().removeIf(key -> key.member().equals(member));
        return before - rows.size();
    }
}
