package com.edgefromzero.forum.tag;

import com.edgefromzero.forum.tag.application.TagSlugTakenException;
import com.edgefromzero.forum.tag.application.TagStore;
import com.edgefromzero.forum.tag.application.TagView;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.tag.domain.Tag;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * {@code forum.tags} and {@code forum.thread_tags} in memory; rows are copied in and out like a database would. Every
 * Thread counts as visible; {@code hiddenThreads} are left out of the counts.
 */
public class FakeTagStore implements TagStore {

    private final Map<UUID, Tag> rows = new LinkedHashMap<>();
    /** The Tags of each Thread. */
    public final Map<UUID, Set<UUID>> threadTags = new LinkedHashMap<>();
    /** Threads the counts leave out, as hidden or pending ones. */
    public final Set<UUID> hiddenThreads = new HashSet<>();
    /** When set, the next insert loses a concurrent create of the same Slug. */
    public boolean loseNextInsert;

    public int writes;

    public void put(Tag tag) {
        rows.put(tag.id(), copy(tag));
    }

    public Optional<Tag> row(UUID id) {
        return Optional.ofNullable(rows.get(id)).map(FakeTagStore::copy);
    }

    @Override
    public List<TagView> listWithThreadCounts() {
        return rows.values().stream()
                .sorted(Comparator.comparing((Tag t) -> t.name().toLowerCase(Locale.ROOT))
                        .thenComparing(Tag::slug))
                .map(t -> new TagView(t.id(), t.slug(), t.name(), threadCount(t.id())))
                .toList();
    }

    @Override
    public long threadCount(UUID tagId) {
        return threadTags.entrySet().stream()
                .filter(e -> !hiddenThreads.contains(e.getKey()))
                .filter(e -> e.getValue().contains(tagId))
                .count();
    }

    @Override
    public Optional<Tag> findById(UUID id) {
        return row(id);
    }

    @Override
    public Optional<Tag> findBySlug(String slug) {
        return rows.values().stream()
                .filter(t -> t.slug().equals(slug))
                .findFirst()
                .map(FakeTagStore::copy);
    }

    @Override
    public boolean slugTaken(String slug, UUID except) {
        return rows.values().stream().anyMatch(t -> t.slug().equals(slug) && !t.id().equals(except));
    }

    @Override
    public void insert(Tag tag, String actor) {
        if (loseNextInsert || slugTaken(tag.slug(), null)) {
            loseNextInsert = false;
            throw new TagSlugTakenException(new IllegalStateException("tags_slug_uq"));
        }
        writes++;
        rows.put(tag.id(), copy(tag));
    }

    @Override
    public boolean rename(Tag tag, String actor) {
        if (!rows.containsKey(tag.id())) {
            return false;
        }
        writes++;
        rows.put(tag.id(), copy(tag));
        return true;
    }

    @Override
    public boolean delete(UUID id) {
        if (rows.remove(id) == null) {
            return false;
        }
        writes++;
        threadTags.values().forEach(tags -> tags.remove(id));
        return true;
    }

    @Override
    public Set<UUID> lockExisting(Set<UUID> ids) {
        var found = new HashSet<>(ids);
        found.retainAll(rows.keySet());
        return found;
    }

    @Override
    public void replaceThreadTags(UUID threadId, Set<UUID> tagIds, Instant now) {
        threadTags.put(threadId, new LinkedHashSet<>(tagIds));
    }

    @Override
    public Map<UUID, List<ThreadTag>> tagsOf(Collection<UUID> threadIds) {
        var result = new LinkedHashMap<UUID, List<ThreadTag>>();
        for (var threadId : threadIds) {
            var ids = threadTags.getOrDefault(threadId, Set.of());
            if (ids.isEmpty()) {
                continue;
            }
            var tags = new ArrayList<ThreadTag>();
            ids.stream()
                    .map(rows::get)
                    .sorted(Comparator.comparing((Tag t) -> t.name().toLowerCase(Locale.ROOT))
                            .thenComparing(Tag::slug))
                    .forEach(t -> tags.add(new ThreadTag(t.slug(), t.name())));
            result.put(threadId, tags);
        }
        return result;
    }

    private static Tag copy(Tag t) {
        return new Tag(t.id(), t.slug(), t.name(), t.createdAt(), t.updatedAt());
    }
}
