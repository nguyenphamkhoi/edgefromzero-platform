package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.forum.reaction.domain.ReactionKind;
import java.util.Map;

/**
 * The number of Reactions of each kind on one post. The components carry the kinds' codes as names, so the JSON is
 * {@code {"thumbs_up": n, "heart": n, ...}} as FRM-06 §2 shows.
 */
public record ReactionCounts(int thumbs_up, int heart, int target, int bulb, int laugh) {

    static final ReactionCounts NONE = new ReactionCounts(0, 0, 0, 0, 0);

    static ReactionCounts of(Map<ReactionKind, Integer> counts) {
        return new ReactionCounts(
                counts.getOrDefault(ReactionKind.THUMBS_UP, 0),
                counts.getOrDefault(ReactionKind.HEART, 0),
                counts.getOrDefault(ReactionKind.TARGET, 0),
                counts.getOrDefault(ReactionKind.BULB, 0),
                counts.getOrDefault(ReactionKind.LAUGH, 0));
    }
}
