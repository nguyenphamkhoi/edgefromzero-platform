package com.edgefromzero.forum.activity.application;

import com.edgefromzero.forum.activity.domain.ActivityList;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The reads of a Member's Forum activity over {@code forum.threads}, {@code replies} and {@code reactions} (Phase 2
 * decision 21). A post counts only while it is visible and not deleted, in a visible, not deleted Thread; the filter is
 * in the queries.
 */
public interface ActivityStore {

    /** The counts of each author among {@code authorIds}, in one query per figure; an author without any is absent. */
    Map<UUID, PostCounts> countsOf(Set<UUID> authorIds);

    /** One page of {@code list} for {@code authorId}, in one query, thread titles included. */
    List<ActivityItem> list(UUID authorId, ActivityList list, int offset, int limit);

    /** The number of items of {@code list} for {@code authorId}. */
    long count(UUID authorId, ActivityList list);

    /** An author's counts; {@code reactionsByKind} holds only the kinds received. */
    record PostCounts(long threads, long replies, long acceptedAnswers, Map<ReactionKind, Long> reactionsByKind) {

        public static final PostCounts NONE = new PostCounts(0, 0, 0, Map.of());

        public PostCounts {
            reactionsByKind = reactionsByKind.isEmpty() ? Map.of() : new EnumMap<>(reactionsByKind);
        }

        public long reactionsReceived() {
            return reactionsByKind.values().stream().mapToLong(Long::longValue).sum();
        }

        public long reactions(ReactionKind kind) {
            return reactionsByKind.getOrDefault(kind, 0L);
        }
    }
}
