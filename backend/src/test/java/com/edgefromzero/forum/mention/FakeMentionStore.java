package com.edgefromzero.forum.mention;

import com.edgefromzero.forum.mention.application.MentionStore;
import com.edgefromzero.forum.mention.domain.MentionTarget;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** In-memory {@link MentionStore} for the forum's unit tests. */
public class FakeMentionStore implements MentionStore {

    private record Key(MentionTarget type, UUID targetId) {}

    private final Map<Key, Set<UUID>> rows = new HashMap<>();

    /** The Members recorded for the post, for assertions. */
    public Set<UUID> of(MentionTarget type, UUID targetId) {
        return Set.copyOf(rows.getOrDefault(new Key(type, targetId), Set.of()));
    }

    @Override
    public Set<UUID> mentionedIn(MentionTarget type, UUID targetId) {
        return of(type, targetId);
    }

    @Override
    public void insert(MentionTarget type, UUID targetId, Collection<UUID> userIds, Instant now) {
        rows.computeIfAbsent(new Key(type, targetId), key -> new HashSet<>()).addAll(userIds);
    }

    @Override
    public void delete(MentionTarget type, UUID targetId, Collection<UUID> userIds) {
        var recorded = rows.get(new Key(type, targetId));
        if (recorded != null) {
            recorded.removeAll(userIds);
        }
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var count = 0;
        for (var recorded : rows.values()) {
            if (recorded.remove(userId)) {
                count++;
            }
        }
        return count;
    }
}
