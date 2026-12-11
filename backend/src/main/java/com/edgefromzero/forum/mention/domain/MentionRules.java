package com.edgefromzero.forum.mention.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The counting rules of Mentions (FRM-05): at most {@link #MAX} distinct Members per post, the first in document order;
 * the author's own handle is linked but never recorded; an edit records only the Members not recorded yet and drops
 * the ones no longer named.
 */
public final class MentionRules {

    /** The most Members one post links and records. */
    public static final int MAX = 10;

    private MentionRules() {}

    /**
     * The handles to link: those of {@code handlesInOrder} that {@code known} answers, in order, at most {@code room}.
     *
     * @param known handle (lower case) → Member id
     */
    public static List<String> firstKnown(List<String> handlesInOrder, Map<String, UUID> known, int room) {
        var linked = new ArrayList<String>();
        for (var handle : handlesInOrder) {
            if (linked.size() >= room) {
                break;
            }
            if (known.containsKey(handle) && !linked.contains(handle)) {
                linked.add(handle);
            }
        }
        return linked;
    }

    /**
     * What a save of a post changes.
     *
     * @param mentioned every Member the post now mentions, in document order, never the author
     * @param added the ones not recorded before (the ones to tell)
     * @param removed the recorded ones the post no longer names
     */
    public record Change(List<UUID> mentioned, List<UUID> added, Set<UUID> removed) {

        public Change {
            mentioned = List.copyOf(mentioned);
            added = List.copyOf(added);
            removed = Set.copyOf(removed);
        }

        /**
         * @param linkedInOrder the Members linked in the saved body, in document order (at most {@link #MAX})
         * @param recorded the Members recorded for the post before this save
         */
        public static Change of(Collection<UUID> linkedInOrder, UUID authorId, Set<UUID> recorded) {
            Objects.requireNonNull(authorId, "authorId");
            var mentioned = new LinkedHashSet<UUID>();
            for (var id : linkedInOrder) {
                if (!id.equals(authorId)) {
                    mentioned.add(id);
                }
            }
            var added = mentioned.stream().filter(id -> !recorded.contains(id)).toList();
            var removed = new LinkedHashSet<>(recorded);
            removed.removeAll(mentioned);
            return new Change(List.copyOf(mentioned), added, removed);
        }
    }
}
