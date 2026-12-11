package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.forum.reaction.domain.ReactionKind;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Reactions of one post as everyone sees them: the counts per kind, and {@code mine}, the kinds the caller put on it
 * in the fixed order of the set (empty for a guest). Never who reacted.
 */
public record ReactionsView(
        ReactionCounts counts,

        @ArraySchema(schema = @Schema(allowableValues = {"thumbs_up", "heart", "target", "bulb", "laugh"}))
        List<String> mine) {

    private static final ReactionsView NONE = new ReactionsView(ReactionCounts.NONE, List.of());

    /** A post without Reactions, or one that cannot take any (a deleted Reply). */
    public static ReactionsView none() {
        return NONE;
    }

    static ReactionsView of(Map<ReactionKind, Integer> counts, Set<ReactionKind> mine) {
        if (counts.isEmpty() && mine.isEmpty()) {
            return NONE;
        }
        var codes = Arrays.stream(ReactionKind.values())
                .filter(mine::contains)
                .map(ReactionKind::code)
                .toList();
        return new ReactionsView(ReactionCounts.of(counts), codes);
    }
}
