package com.edgefromzero.forum.reaction;

import com.edgefromzero.forum.reaction.application.ReactionStore;
import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** {@code forum.reactions} in memory; counts the reads so a test can check there is one query per page. */
public class FakeReactionStore implements ReactionStore {

    private final Map<Reaction, Instant> rows = new LinkedHashMap<>();
    public int countQueries;
    public int kindQueries;

    public void put(Reaction reaction, Instant at) {
        rows.put(reaction, at);
    }

    public Map<Reaction, Instant> rows() {
        return Map.copyOf(rows);
    }

    @Override
    public boolean delete(Reaction reaction) {
        return rows.remove(reaction) != null;
    }

    @Override
    public void insert(Reaction reaction, Instant at) {
        rows.putIfAbsent(reaction, at);
    }

    @Override
    public Map<UUID, Map<ReactionKind, Integer>> countsOf(ReactionTarget targetType, Collection<UUID> targetIds) {
        countQueries++;
        var counts = new HashMap<UUID, Map<ReactionKind, Integer>>();
        rows.keySet().stream()
                .filter(r -> r.targetType() == targetType && targetIds.contains(r.targetId()))
                .forEach(r -> counts.computeIfAbsent(r.targetId(), id -> new EnumMap<>(ReactionKind.class))
                        .merge(r.kind(), 1, Integer::sum));
        return counts;
    }

    @Override
    public Map<UUID, Set<ReactionKind>> kindsOf(ReactionTarget targetType, Collection<UUID> targetIds, UUID userId) {
        kindQueries++;
        var kinds = new HashMap<UUID, Set<ReactionKind>>();
        rows.keySet().stream()
                .filter(r -> r.targetType() == targetType
                        && targetIds.contains(r.targetId())
                        && r.userId().equals(userId))
                .forEach(r -> kinds.computeIfAbsent(r.targetId(), id -> EnumSet.noneOf(ReactionKind.class))
                        .add(r.kind()));
        return kinds;
    }

    @Override
    public List<ExportedReaction> reactedBy(UUID userId) {
        return List.of();
    }
}
