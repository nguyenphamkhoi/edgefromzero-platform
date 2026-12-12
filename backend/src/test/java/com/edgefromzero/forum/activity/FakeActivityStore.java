package com.edgefromzero.forum.activity;

import com.edgefromzero.forum.activity.application.ActivityItem;
import com.edgefromzero.forum.activity.application.ActivityStore;
import com.edgefromzero.forum.activity.domain.ActivityList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link ActivityStore}: the counts and list items a test plants, already filtered as the SQL would. */
public class FakeActivityStore implements ActivityStore {

    private final Map<UUID, PostCounts> counts = new HashMap<>();
    private final Map<UUID, Map<ActivityList, List<ActivityItem>>> items = new HashMap<>();

    /** The author ids of each {@link #countsOf} call. */
    public final List<Set<UUID>> countCalls = new ArrayList<>();

    public void putCounts(UUID authorId, PostCounts postCounts) {
        counts.put(authorId, postCounts);
    }

    public void add(UUID authorId, ActivityList list, ActivityItem item) {
        items.computeIfAbsent(authorId, key -> new HashMap<>())
                .computeIfAbsent(list, key -> new ArrayList<>())
                .add(item);
    }

    @Override
    public Map<UUID, PostCounts> countsOf(Set<UUID> authorIds) {
        countCalls.add(Set.copyOf(authorIds));
        var result = new HashMap<UUID, PostCounts>();
        authorIds.stream().filter(counts::containsKey).forEach(id -> result.put(id, counts.get(id)));
        return result;
    }

    @Override
    public List<ActivityItem> list(UUID authorId, ActivityList list, int offset, int limit) {
        var all = of(authorId, list);
        return all.subList(Math.min(offset, all.size()), Math.min(offset + limit, all.size()));
    }

    @Override
    public long count(UUID authorId, ActivityList list) {
        return of(authorId, list).size();
    }

    private List<ActivityItem> of(UUID authorId, ActivityList list) {
        return items.getOrDefault(authorId, Map.of()).getOrDefault(list, List.of());
    }
}
